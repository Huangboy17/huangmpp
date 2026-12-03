import assert from 'node:assert/strict';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import healthHandler from './api/v1/mpp/health.js';
import parseHandler from './api/v1/mpp/parse.js';

const args = process.argv.slice(2);
function getArg(name) {
  const idx = args.indexOf(name);
  return idx >= 0 && idx + 1 < args.length ? args[idx + 1] : null;
}

const remoteUrl = getArg('--url');
const apiKey = getArg('--api-key') || process.env.MPP_API_KEY || 'poc-test-secret-key';
const mpp1Path = getArg('--mpp1') || process.env.TEST_MPP1;
const mpp2Path = getArg('--mpp2') || process.env.TEST_MPP2;
const mppPwdPath = getArg('--mpp-pwd') || process.env.TEST_MPP_PWD;
const mppPwdSecret = getArg('--mpp-pwd-secret') || process.env.TEST_MPP_PWD_SECRET || 'HuangTest123';

if (!mpp1Path || !mpp2Path) {
  console.error('Usage: node test-poc.mjs --mpp1 <path1> --mpp2 <path2> [--url https://preview.vercel.app] [--api-key <key>]');
  process.exit(1);
}

async function postMultipart(baseUrl, { filename, buffer, password, includeTimephased, key = apiKey }) {
  const form = new FormData();
  if (buffer !== null) {
    form.append('file', new Blob([buffer]), filename);
  }
  if (password !== undefined) {
    form.append('password', password);
  }
  if (includeTimephased !== undefined) {
    form.append('includeTimephased', String(includeTimephased));
  }
  const headers = {};
  if (key !== null) {
    headers['X-API-Key'] = key;
  }
  const resp = await fetch(`${baseUrl}/api/v1/mpp/parse`, {
    method: 'POST',
    headers,
    body: form,
  });
  const text = await resp.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = { raw: text };
  }
  return { status: resp.status, json, headers: resp.headers };
}

async function runSuite(baseUrl, isLocal) {
  const results = [];
  async function test(name, fn) {
    const t0 = Date.now();
    try {
      const detail = await fn();
      results.push({ name, ok: true, ms: Date.now() - t0, detail: detail || '' });
      console.log(`[PASS] ${name} (${Date.now() - t0}ms) ${detail || ''}`);
    } catch (err) {
      results.push({ name, ok: false, ms: Date.now() - t0, error: err.message });
      console.error(`[FAIL] ${name}: ${err.message}`);
    }
  }

  const buf1 = fs.readFileSync(mpp1Path);
  const buf2 = fs.readFileSync(mpp2Path);

  await test('1. GET /api/v1/mpp/health', async () => {
    const resp = await fetch(`${baseUrl}/api/v1/mpp/health`);
    const json = await resp.json();
    assert.equal(resp.status, 200);
    assert.equal(json.status, 'ok');
    assert.equal(json.binary.ready, true);
    return `platform=${json.runtime.platform}/${json.runtime.arch} binary=${(json.binary.sizeBytes / 1024 / 1024).toFixed(1)}MB`;
  });

  await test('2. Auth rejection (wrong X-API-Key -> 401)', async () => {
    const r = await postMultipart(baseUrl, { filename: 'a.mpp', buffer: buf1, key: 'wrong-key' });
    assert.equal(r.status, 401);
    assert.equal(r.json.code, 'UNAUTHORIZED');
    return `status=${r.status} code=${r.json.code}`;
  });

  await test('3. Real MPP #1 (32 tasks, 26 rels, 41 res, 30 asgn, 30 tp)', async () => {
    const r = await postMultipart(baseUrl, { filename: 'DuAnSo1.mpp', buffer: buf1 });
    assert.equal(r.status, 200, JSON.stringify(r.json));
    assert.equal(r.json.tasks.length, 32);
    assert.equal(r.json.relations.length, 26);
    assert.equal(r.json.resources.length, 41);
    assert.equal(r.json.assignments.length, 30);
    assert.equal(r.json.timephasedData.length, 30);
    assert.equal(r.json.metadata.sourceFile, 'DuAnSo1.mpp');
    assert.equal(r.json.errors.length, 0);
    return `tasks=32 rels=26 res=41 asgn=30 tp=30`;
  });

  await test('4. Real MPP #1 with includeTimephased=false', async () => {
    const r = await postMultipart(baseUrl, { filename: 'DuAnSo1.mpp', buffer: buf1, includeTimephased: false });
    assert.equal(r.status, 200);
    assert.equal(r.json.tasks.length, 32);
    assert.equal(r.json.timephasedData.length, 0);
    return `tasks=32 tp=0`;
  });

  await test('5. Real MPP #2 (145 tasks, 112 rels, 1 res, 0 asgn)', async () => {
    const r = await postMultipart(baseUrl, { filename: 'Timeline145.mpp', buffer: buf2 });
    assert.equal(r.status, 200, JSON.stringify(r.json));
    assert.equal(r.json.tasks.length, 145);
    assert.equal(r.json.relations.length, 112);
    assert.equal(r.json.resources.length, 1);
    assert.equal(r.json.assignments.length, 0);
    assert.equal(r.json.timephasedData.length, 0);
    assert.equal(r.json.errors.length, 0);
    return `tasks=145 rels=112 res=1 asgn=0`;
  });

  await test('6. Invalid format (XML renamed to .mpp -> 415)', async () => {
    const xmlBuf = Buffer.from('<?xml version="1.0"?><Project></Project>', 'utf8');
    const r = await postMultipart(baseUrl, { filename: 'fake.mpp', buffer: xmlBuf });
    assert.equal(r.status, 415);
    assert.equal(r.json.code, 'INVALID_MPP_SIGNATURE');
    return `status=415 code=${r.json.code}`;
  });

  await test('7. Empty file (0 bytes -> 400)', async () => {
    const r = await postMultipart(baseUrl, { filename: 'empty.mpp', buffer: Buffer.alloc(0) });
    assert.equal(r.status, 400);
    assert.equal(r.json.code, 'EMPTY_FILE');
    return `status=400 code=${r.json.code}`;
  });

  await test('8. Corrupted OLE2 binary (.mpp -> 422)', async () => {
    const corrupt = Buffer.concat([
      Buffer.from([0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1]),
      Buffer.alloc(512, 0xaa),
    ]);
    const r = await postMultipart(baseUrl, { filename: 'corrupt.mpp', buffer: corrupt });
    assert.equal(r.status, 422);
    assert.equal(r.json.code, 'MPP_PARSE_FAILED');
    return `status=422 code=${r.json.code}`;
  });

  if (mppPwdPath && fs.existsSync(mppPwdPath)) {
    const bufPwd = fs.readFileSync(mppPwdPath);
    await test('9a. Password-protected MPP without password -> 422', async () => {
      const r = await postMultipart(baseUrl, { filename: 'locked.mpp', buffer: bufPwd });
      assert.equal(r.status, 422, JSON.stringify(r.json));
      assert.equal(r.json.code, 'MPP_PASSWORD_REQUIRED');
      return `status=422 code=${r.json.code}`;
    });
    await test('9b. Password-protected MPP with correct password -> 200', async () => {
      const r = await postMultipart(baseUrl, { filename: 'locked.mpp', buffer: bufPwd, password: mppPwdSecret });
      assert.equal(r.status, 200, JSON.stringify(r.json));
      assert.ok(r.json.tasks.length >= 1);
      return `status=200 tasks=${r.json.tasks.length}`;
    });
  }

  await test('10. Two concurrent requests (MPP #1 + MPP #2 in parallel)', async () => {
    const [r1, r2] = await Promise.all([
      postMultipart(baseUrl, { filename: 'c1.mpp', buffer: buf1 }),
      postMultipart(baseUrl, { filename: 'c2.mpp', buffer: buf2 }),
    ]);
    assert.equal(r1.status, 200);
    assert.equal(r2.status, 200);
    assert.equal(r1.json.tasks.length, 32);
    assert.equal(r2.json.tasks.length, 145);
    return `both 200 OK (32 & 145 tasks)`;
  });

  if (isLocal) {
    await test('11. Oversized file (> configured MPP_MAX_FILE_BYTES -> 413)', async () => {
      const prev = process.env.MPP_MAX_FILE_BYTES;
      process.env.MPP_MAX_FILE_BYTES = '102400'; // 100 KB for test
      try {
        const r = await postMultipart(baseUrl, { filename: 'big.mpp', buffer: buf1 });
        assert.equal(r.status, 413);
        assert.equal(r.json.code, 'FILE_TOO_LARGE');
        return `status=413 code=${r.json.code}`;
      } finally {
        if (prev === undefined) delete process.env.MPP_MAX_FILE_BYTES;
        else process.env.MPP_MAX_FILE_BYTES = prev;
      }
    });

    await test('12. Executable error (missing binary -> 500)', async () => {
      process.env.MPP_INTERNAL_BINARY_OVERRIDE = '/nonexistent/binary';
      try {
        const r = await postMultipart(baseUrl, { filename: 'err.mpp', buffer: buf1 });
        assert.equal(r.status, 500);
        assert.equal(r.json.code, 'BINARY_MISSING');
        return `status=500 code=${r.json.code}`;
      } finally {
        delete process.env.MPP_INTERNAL_BINARY_OVERRIDE;
      }
    });

    await test('13. Timeout (MPP_PARSE_TIMEOUT_MS=1 -> 504)', async () => {
      const prev = process.env.MPP_PARSE_TIMEOUT_MS;
      process.env.MPP_PARSE_TIMEOUT_MS = '1';
      try {
        const r = await postMultipart(baseUrl, { filename: 'slow.mpp', buffer: buf2 });
        assert.equal(r.status, 504);
        assert.equal(r.json.code, 'PARSE_TIMEOUT');
        return `status=504 code=${r.json.code}`;
      } finally {
        if (prev === undefined) delete process.env.MPP_PARSE_TIMEOUT_MS;
        else process.env.MPP_PARSE_TIMEOUT_MS = prev;
      }
    });

    await test('14. Zero leftover temp .mpp files in /tmp', async () => {
      const leftover = fs.readdirSync(os.tmpdir()).filter((f) => f.startsWith('mpp-') && f.endsWith('.mpp'));
      assert.equal(leftover.length, 0, `Leftover temp files: ${leftover.join(', ')}`);
      return `leftover=0`;
    });
  }

  const failed = results.filter((r) => !r.ok);
  console.log(`\n=== SUMMARY: ${results.length - failed.length}/${results.length} PASSED ===`);
  if (failed.length > 0) {
    process.exitCode = 1;
  }
}

if (remoteUrl) {
  await runSuite(remoteUrl.replace(/\/$/, ''), false);
} else {
  process.env.MPP_API_KEY = apiKey;
  const server = http.createServer(async (req, res) => {
    const urlPath = (req.url || '').split('?')[0];
    if (urlPath === '/api/v1/mpp/health') return healthHandler(req, res);
    if (urlPath === '/api/v1/mpp/parse') return parseHandler(req, res);
    res.statusCode = 404;
    res.end('Not found');
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  try {
    await runSuite(`http://127.0.0.1:${port}`, true);
  } finally {
    server.close();
  }
}
