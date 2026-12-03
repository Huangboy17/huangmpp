import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import Busboy from 'busboy';
import {
  authenticateRequest,
  getHeader,
  getParserConfig,
  hasOle2Magic,
  instanceSemaphore,
  resolveExecutableBinary,
  runNativeParser,
  sanitizeDisplayFilename,
  sendJson,
  validateParseResultSchema,
} from '../../../lib/mpp-runtime.js';

// Disable Next/Vercel default body parser so Busboy streams multipart/form-data cleanly
export const config = {
  api: {
    bodyParser: false,
  },
};

function parseMultipartUpload(req, maxFileBytes) {
  return new Promise((resolve, reject) => {
    const contentType = getHeader(req, 'content-type') || '';
    if (!contentType.toLowerCase().includes('multipart/form-data')) {
      const err = new Error('Content-Type must be multipart/form-data');
      err.status = 400;
      err.code = 'INVALID_CONTENT_TYPE';
      return reject(err);
    }

    const bb = Busboy({
      headers: req.headers,
      limits: {
        files: 1,
        fields: 10,
        fileSize: maxFileBytes,
      },
    });

    const fields = {};
    let fileBufferChunks = [];
    let fileReceived = false;
    let fileTruncated = false;
    let originalFilename = 'upload.mpp';
    let totalBytes = 0;

    bb.on('field', (name, val) => {
      if (name === 'password' || name === 'includeTimephased' || name === 'projectId') {
        fields[name] = val;
      }
    });

    bb.on('file', (name, stream, info) => {
      if (name !== 'file') {
        stream.resume();
        return;
      }
      fileReceived = true;
      originalFilename = sanitizeDisplayFilename(info?.filename);

      stream.on('data', (chunk) => {
        totalBytes += chunk.length;
        if (totalBytes <= maxFileBytes) {
          fileBufferChunks.push(chunk);
        }
      });

      stream.on('limit', () => {
        fileTruncated = true;
        fileBufferChunks = [];
      });
    });

    bb.on('error', () => {
      const err = new Error('Malformed multipart/form-data payload');
      err.status = 400;
      err.code = 'INVALID_MULTIPART';
      reject(err);
    });

    bb.on('finish', () => {
      if (!fileReceived) {
        const err = new Error('Missing multipart field "file"');
        err.status = 400;
        err.code = 'MISSING_FILE';
        return reject(err);
      }
      if (fileTruncated || totalBytes > maxFileBytes) {
        const err = new Error(`File size exceeds configured limit (${maxFileBytes} bytes)`);
        err.status = 413;
        err.code = 'FILE_TOO_LARGE';
        return reject(err);
      }
      resolve({
        fields,
        originalFilename,
        buffer: Buffer.concat(fileBufferChunks),
        sizeBytes: totalBytes,
      });
    });

    req.pipe(bb);
  });
}

export default async function handler(req, res) {
  const requestId = crypto.randomUUID();
  const startedAt = Date.now();

  if (req.method !== 'POST') {
    return sendJson(res, 405, {
      code: 'METHOD_NOT_ALLOWED',
      message: 'Only POST is supported',
      requestId,
    }, requestId);
  }

  // 1. Authenticate user / service caller
  const auth = await authenticateRequest(req);
  if (!auth.ok) {
    return sendJson(res, auth.status, {
      code: auth.code,
      message: auth.message,
      requestId,
    }, requestId);
  }

  const parserConfig = getParserConfig();

  // 2. Parse multipart upload and validate size/format/OLE2 magic bytes
  let upload;
  try {
    upload = await parseMultipartUpload(req, parserConfig.maxFileBytes);
  } catch (err) {
    return sendJson(res, err.status || 400, {
      code: err.code || 'INVALID_REQUEST',
      message: err.message || 'Invalid upload request',
      requestId,
    }, requestId);
  }

  if (upload.sizeBytes === 0) {
    return sendJson(res, 400, {
      code: 'EMPTY_FILE',
      message: 'Uploaded MPP file is empty (0 bytes)',
      requestId,
    }, requestId);
  }

  if (!upload.originalFilename.toLowerCase().endsWith('.mpp')) {
    return sendJson(res, 415, {
      code: 'UNSUPPORTED_FORMAT',
      message: 'Only Microsoft Project binary .mpp files are supported',
      requestId,
    }, requestId);
  }

  if (!hasOle2Magic(upload.buffer)) {
    return sendJson(res, 415, {
      code: 'INVALID_MPP_SIGNATURE',
      message: 'File does not have a valid Microsoft Project binary OLE2 header (renamed XML or unsupported file)',
      requestId,
    }, requestId);
  }

  // Per-instance concurrency guard
  if (!instanceSemaphore.tryAcquire(parserConfig.maxConcurrentPerInstance)) {
    res.setHeader('Retry-After', '3');
    return sendJson(res, 429, {
      code: 'INSTANCE_BUSY',
      message: 'Parser instance is currently at concurrency capacity; please retry shortly',
      requestId,
    }, requestId);
  }

  const tempFilePath = path.join(os.tmpdir(), `mpp-${crypto.randomUUID()}.mpp`);
  try {
    // 3. Write uploaded buffer to random /tmp path
    await fs.promises.writeFile(tempFilePath, upload.buffer, { mode: 0o600 });

    // 4. Resolve fixed bundled native binary & execute via child_process.execFile
    const binaryPath = await resolveExecutableBinary();
    const includeTimephased = String(upload.fields.includeTimephased ?? 'true').toLowerCase() !== 'false';
    const password = typeof upload.fields.password === 'string' && upload.fields.password.length > 0
      ? upload.fields.password
      : undefined;

    const { exitCode, parsed } = await runNativeParser({
      binaryPath,
      tempFilePath,
      displayName: upload.originalFilename,
      password,
      includeTimephased,
      timeoutMs: parserConfig.timeoutMs,
      maxStdoutBytes: parserConfig.maxStdoutBytes,
    });

    // 5 & 6. Validate output JSON schema
    if (!validateParseResultSchema(parsed)) {
      return sendJson(res, 502, {
        code: 'INVALID_PARSER_SCHEMA',
        message: 'Parser returned an unexpected JSON structure',
        requestId,
      }, requestId);
    }

    if (exitCode !== 0 || (parsed.errors && parsed.errors.length > 0)) {
      const combined = (parsed.errors || []).join(' ').toLowerCase();
      const isPasswordErr = combined.includes('password') || combined.includes('mat khau');
      return sendJson(res, 422, {
        code: isPasswordErr ? 'MPP_PASSWORD_REQUIRED' : 'MPP_PARSE_FAILED',
        message: isPasswordErr
          ? 'File MPP duoc bao ve bang mat khau hoac mat khau khong dung'
          : 'Khong the doc file MPP (file bi hong hoac phien ban khong duoc ho tro)',
        errors: parsed.errors || [],
        requestId,
      }, requestId);
    }

    // Safe structured operational log (no password, no API key, no project content, no sensitive path)
    console.info(JSON.stringify({
      event: 'mpp_parse_ok',
      requestId,
      sizeBytes: upload.sizeBytes,
      includeTimephased,
      tasks: parsed.tasks.length,
      relations: parsed.relations.length,
      resources: parsed.resources.length,
      assignments: parsed.assignments.length,
      timephased: parsed.timephasedData.length,
      durationMs: Date.now() - startedAt,
    }));

    // 7. Return normalized ParseResult JSON directly
    return sendJson(res, 200, parsed, requestId);
  } catch (err) {
    if (err.code === 'PARSE_TIMEOUT') {
      return sendJson(res, 504, {
        code: 'PARSE_TIMEOUT',
        message: 'Thoi gian xu ly file MPP vuot qua gioi han cho phep',
        requestId,
      }, requestId);
    }
    if (err.code === 'BINARY_MISSING' || err.code === 'EXECUTABLE_ERROR' || err.code === 'INVALID_PARSER_OUTPUT') {
      console.error(JSON.stringify({
        event: 'mpp_parse_binary_error',
        requestId,
        code: err.code,
        exitCode: err.exitCode ?? null,
        durationMs: Date.now() - startedAt,
      }));
      return sendJson(res, 500, {
        code: err.code,
        message: 'Loi thuc thi trinh doc MPP native tren may chu',
        requestId,
      }, requestId);
    }

    console.error(JSON.stringify({
      event: 'mpp_parse_internal_error',
      requestId,
      durationMs: Date.now() - startedAt,
    }));
    return sendJson(res, 500, {
      code: 'INTERNAL_ERROR',
      message: 'Loi he thong khi xu ly yeu cau',
      requestId,
    }, requestId);
  } finally {
    // 8. Guaranteed cleanup of temp file and concurrency slot even on error
    instanceSemaphore.release();
    try {
      await fs.promises.unlink(tempFilePath);
    } catch {
      // Ignore if file was not yet created
    }
  }
}
