import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { execFile } from 'node:child_process';

export const OLE2_MAGIC = Buffer.from([0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1]);

// Configurable limits via environment variables (no hardcoded 25MB assumption).
// Default max file size is 4 MiB to stay safely below Vercel's default 4.5 MB request body ceiling
// unless VERCEL_SUPPORT_LARGE_REQUEST_BODY=1 (up to 20 MiB beta) is configured on the Vercel plan.
export function getParserConfig() {
  const maxFileBytes = parsePositiveInt(process.env.MPP_MAX_FILE_BYTES, 4 * 1024 * 1024);
  const timeoutMs = parsePositiveInt(process.env.MPP_PARSE_TIMEOUT_MS, 25_000);
  const maxConcurrentPerInstance = parsePositiveInt(process.env.MPP_MAX_CONCURRENT_PER_INSTANCE, 2);
  const maxStdoutBytes = parsePositiveInt(process.env.MPP_MAX_STDOUT_BYTES, 32 * 1024 * 1024);
  return {
    maxFileBytes,
    timeoutMs,
    maxConcurrentPerInstance,
    maxStdoutBytes,
  };
}

function parsePositiveInt(raw, fallback) {
  if (!raw) return fallback;
  const n = Number.parseInt(raw, 10);
  return Number.isFinite(n) && n > 0 ? n : fallback;
}

/**
 * Resolves the bundled Linux x86_64 native executable cleanly.
 * Never accepts user-supplied binary paths.
 * If the bundled file lacks execute permission (e.g., deployed from Windows filesystem),
 * copies it once into /tmp with 0o755 permissions.
 */
export async function resolveExecutableBinary() {
  const bundledPath = process.env.MPP_INTERNAL_BINARY_OVERRIDE
    ? path.resolve(process.env.MPP_INTERNAL_BINARY_OVERRIDE)
    : path.resolve(process.cwd(), 'bin', 'huang-mpp-parser');

  try {
    await fs.promises.access(bundledPath, fs.constants.F_OK);
  } catch {
    const err = new Error('Native parser binary not found in deployment bundle');
    err.code = 'BINARY_MISSING';
    throw err;
  }

  try {
    await fs.promises.access(bundledPath, fs.constants.X_OK);
    return bundledPath;
  } catch {
    // Fallback for read-only deployment bundle missing +x bit: copy once to /tmp and chmod +x
    const tmpBin = path.join(os.tmpdir(), 'huang-mpp-parser-exec');
    let needsCopy = true;
    try {
      const [srcStat, dstStat] = await Promise.all([
        fs.promises.stat(bundledPath),
        fs.promises.stat(tmpBin),
      ]);
      if (srcStat.size === dstStat.size) {
        await fs.promises.access(tmpBin, fs.constants.X_OK);
        needsCopy = false;
      }
    } catch {
      needsCopy = true;
    }

    if (needsCopy) {
      const staging = `${tmpBin}.${crypto.randomUUID()}`;
      await fs.promises.copyFile(bundledPath, staging);
      await fs.promises.chmod(staging, 0o755);
      await fs.promises.rename(staging, tmpBin);
    }
    return tmpBin;
  }
}

/**
 * Per-instance concurrency limiter (explicitly scoped to a single Vercel Function instance,
 * NOT a cluster-wide global rate limiter).
 */
class InstanceSemaphore {
  constructor() {
    this.active = 0;
  }

  tryAcquire(maxConcurrent) {
    if (this.active >= maxConcurrent) {
      return false;
    }
    this.active += 1;
    return true;
  }

  release() {
    this.active = Math.max(0, this.active - 1);
  }
}

export const instanceSemaphore = new InstanceSemaphore();

/**
 * Verifies caller authentication:
 * - If SUPABASE_URL + SUPABASE_ANON_KEY are configured: validates Supabase Bearer JWT via Supabase Auth API.
 * - Else if MPP_API_KEY is configured: validates X-API-Key header using constant-time comparison.
 * - Fails closed (401) if no auth mechanism is configured unless MPP_ALLOW_UNAUTHENTICATED_POC=true.
 */
export async function authenticateRequest(req) {
  const supabaseUrl = process.env.SUPABASE_URL;
  const supabaseAnonKey = process.env.SUPABASE_ANON_KEY;
  const apiKey = process.env.MPP_API_KEY;

  const authHeader = getHeader(req, 'authorization');
  if (supabaseUrl && supabaseAnonKey && authHeader?.startsWith('Bearer ')) {
    const token = authHeader.slice('Bearer '.length).trim();
    if (!token) {
      return { ok: false, status: 401, code: 'UNAUTHORIZED', message: 'Missing bearer token' };
    }
    try {
      const resp = await fetch(`${supabaseUrl.replace(/\/$/, '')}/auth/v1/user`, {
        headers: {
          Authorization: `Bearer ${token}`,
          apikey: supabaseAnonKey,
        },
      });
      if (!resp.ok) {
        return { ok: false, status: 401, code: 'UNAUTHORIZED', message: 'Invalid or expired user session' };
      }
      const user = await resp.json();
      return { ok: true, principalType: 'supabase_user', userId: user.id };
    } catch {
      return { ok: false, status: 401, code: 'AUTH_VERIFY_FAILED', message: 'Unable to verify user session' };
    }
  }

  if (apiKey) {
    const provided = getHeader(req, 'x-api-key') || '';
    const a = Buffer.from(provided, 'utf8');
    const b = Buffer.from(apiKey, 'utf8');
    if (a.length === b.length && a.length > 0 && crypto.timingSafeEqual(a, b)) {
      return { ok: true, principalType: 'api_key', userId: 'service' };
    }
    return { ok: false, status: 401, code: 'UNAUTHORIZED', message: 'Invalid API key' };
  }

  if (process.env.MPP_ALLOW_UNAUTHENTICATED_POC === 'true') {
    return { ok: true, principalType: 'poc_local', userId: 'poc' };
  }

  return {
    ok: false,
    status: 401,
    code: 'AUTH_NOT_CONFIGURED',
    message: 'Authentication is required (configure SUPABASE_URL/SUPABASE_ANON_KEY or MPP_API_KEY)',
  };
}

export function getHeader(req, name) {
  const lower = name.toLowerCase();
  const value = req.headers?.[lower] ?? req.headers?.[name];
  if (Array.isArray(value)) return value[0];
  return typeof value === 'string' ? value : undefined;
}

export function sanitizeDisplayFilename(filename) {
  if (!filename || typeof filename !== 'string') {
    return 'upload.mpp';
  }
  const base = path.basename(filename).replace(/[\r\n\0]/g, '').trim();
  return base.slice(0, 180) || 'upload.mpp';
}

export function hasOle2Magic(buffer) {
  if (!buffer || buffer.length < OLE2_MAGIC.length) {
    return false;
  }
  return buffer.subarray(0, OLE2_MAGIC.length).equals(OLE2_MAGIC);
}

/**
 * Executes the Linux x86_64 native parser binary safely via execFile (shell: false).
 * Password is passed strictly via child environment variable (never argv or logs).
 */
export function runNativeParser({
  binaryPath,
  tempFilePath,
  displayName,
  password,
  includeTimephased,
  timeoutMs,
  maxStdoutBytes,
}) {
  return new Promise((resolve, reject) => {
    const args = [
      tempFilePath,
      '--stdout',
      '--strict-mpp',
      '--display-name',
      displayName,
    ];
    if (!includeTimephased) {
      args.push('--no-timephased');
    }

    const childEnv = {
      PATH: process.env.PATH || '/usr/bin:/bin',
      LANG: 'C.UTF-8',
      LC_ALL: 'C.UTF-8',
      HOME: os.tmpdir(),
    };
    if (password) {
      args.push('--password-env', 'MPP_PASSWORD');
      childEnv.MPP_PASSWORD = password;
    }

    execFile(
      binaryPath,
      args,
      {
        encoding: 'utf8',
        timeout: timeoutMs,
        killSignal: 'SIGKILL',
        maxBuffer: maxStdoutBytes,
        windowsHide: true,
        env: childEnv,
      },
      (error, stdout, stderr) => {
        if (error) {
          // If process timed out or was killed by signal
          if (error.killed || error.signal === 'SIGKILL' || error.signal === 'SIGTERM') {
            const timeoutErr = new Error('Parser execution timed out');
            timeoutErr.code = 'PARSE_TIMEOUT';
            return reject(timeoutErr);
          }

          // Exit code 2 from HuangMPPParserApp returns structured ParseResult JSON on stdout
          if (stdout && stdout.trim().startsWith('{')) {
            try {
              const parsed = JSON.parse(stdout.trim());
              return resolve({ exitCode: error.code ?? 2, parsed });
            } catch {
              // Fall through to exec error
            }
          }

          const execErr = new Error('Native parser execution failed');
          execErr.code = 'EXECUTABLE_ERROR';
          execErr.exitCode = error.code;
          execErr.hasStderr = Boolean(stderr && stderr.trim().length > 0);
          return reject(execErr);
        }

        try {
          const parsed = JSON.parse(stdout.trim());
          return resolve({ exitCode: 0, parsed });
        } catch {
          const invalidJsonErr = new Error('Native parser returned invalid JSON');
          invalidJsonErr.code = 'INVALID_PARSER_OUTPUT';
          return reject(invalidJsonErr);
        }
      }
    );
  });
}

export function validateParseResultSchema(data) {
  if (!data || typeof data !== 'object') return false;
  const requiredArrays = [
    'tasks',
    'relations',
    'resources',
    'assignments',
    'timephasedData',
    'warnings',
    'errors',
  ];
  for (const key of requiredArrays) {
    if (!Array.isArray(data[key])) return false;
  }
  return 'project' in data;
}

export function sendJson(res, statusCode, payload, requestId) {
  res.statusCode = statusCode;
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Cache-Control', 'no-store');
  if (requestId) {
    res.setHeader('X-Request-Id', requestId);
  }
  res.end(JSON.stringify(payload));
}
