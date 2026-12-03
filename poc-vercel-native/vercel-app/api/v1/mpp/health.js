import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import {
  getParserConfig,
  instanceSemaphore,
  resolveExecutableBinary,
  sendJson,
} from '../../../lib/mpp-runtime.js';

export default async function handler(req, res) {
  const requestId = crypto.randomUUID();
  if (req.method !== 'GET') {
    return sendJson(res, 405, {
      code: 'METHOD_NOT_ALLOWED',
      message: 'Only GET is supported',
      requestId,
    }, requestId);
  }

  const config = getParserConfig();
  let binaryReady = false;
  let binarySizeBytes = null;
  let binaryError = null;

  try {
    const binPath = await resolveExecutableBinary();
    const stat = await fs.promises.stat(binPath);
    binaryReady = true;
    binarySizeBytes = stat.size;
  } catch (err) {
    binaryReady = false;
    binaryError = err.code || 'BINARY_UNAVAILABLE';
  }

  const status = binaryReady ? 200 : 503;
  return sendJson(res, status, {
    status: binaryReady ? 'ok' : 'degraded',
    service: 'huang-mpp-parser-vercel-poc',
    runtime: {
      nodeVersion: process.version,
      platform: process.platform,
      arch: process.arch,
      tmpDirAvailable: fs.existsSync(os.tmpdir()),
    },
    binary: {
      ready: binaryReady,
      sizeBytes: binarySizeBytes,
      errorCode: binaryError,
    },
    limits: {
      maxFileBytes: config.maxFileBytes,
      timeoutMs: config.timeoutMs,
      maxConcurrentPerInstance: config.maxConcurrentPerInstance,
      activeInThisInstance: instanceSemaphore.active,
    },
    requestId,
    timestamp: new Date().toISOString(),
  }, requestId);
}
