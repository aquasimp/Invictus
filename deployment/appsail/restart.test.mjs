// Integration test for the real Sites worker and three independent Spring processes.
// Only the private bucket and the AppSail hostname are substituted locally.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { once } from 'node:events';
import { mkdtemp, rm } from 'node:fs/promises';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join, resolve } from 'node:path';
import { test } from 'node:test';
import { setTimeout as delay } from 'node:timers/promises';
import worker from './worker.mjs';

const sha256 = value => createHash('sha256').update(value).digest('hex');
const jar = resolve(process.argv[2] ?? 'target/invictus-1.0.0.jar');

test('Only read requests wait for Spring readiness, with a finite retry budget', async t => {
  const env = {
    INVICTUS_GATEWAY: randomBytes(32).toString('hex'),
    BUCKET: { head: async () => ({ etag: 'version-' + calls }) },
  };
  let calls = 0;
  let reply;
  const http = globalThis.fetch;
  globalThis.assets = {};
  t.after(() => {
    globalThis.fetch = http;
    delete globalThis.assets;
  });
  globalThis.fetch = async (url, options) => {
    assert.equal(options.headers.get('X-Invictus-Version'), 'version-' + calls);
    calls++;
    return reply();
  };
  const visit = (method = 'GET') => worker.fetch(new Request('https://site.invalid/explore', { method }), env);
  const app = { 'X-Invictus-Backend': 'appsail' };
  const starting = () => new Response(null, { status: 503, headers: app });
  reply = () => calls === 1 ? starting() : new Response('Ready', { headers: app });
  const ready = await visit();
  assert.equal(ready.status, 200);
  assert.equal(await ready.text(), 'Ready');
  assert.equal(ready.headers.get('X-Invictus-Startup-Retries'), '1');
  assert.equal(calls, 2);
  reply = starting;
  assert.equal((await visit('POST')).status, 503);
  assert.equal(calls, 3);
  reply = () => new Response('Unconfirmed', { status: 503, headers: { ...app, 'Retry-After': '3' } });
  assert.equal(await (await visit()).text(), 'Unconfirmed');
  assert.equal(calls, 4);
  reply = () => new Response(null, { status: 503 });
  assert.equal((await visit()).status, 503);
  assert.equal(calls, 5);
  reply = starting;
  const exhausted = await visit('HEAD');
  assert.equal(exhausted.status, 503);
  assert.equal(exhausted.headers.get('Retry-After'), '5');
  assert.equal(calls, 10);
  env.BUCKET.head = async () => null;
  assert.equal((await visit()).status, 503);
  assert.equal(calls, 10);
});

test('Sites restores saved work after a Java restart and rejects an unconfirmed write',
  { timeout: 120000 }, async t => {
    const key = randomBytes(32).toString('hex');
    const email = 'participant@example.test';
    const password = randomBytes(24).toString('hex');
    const local = await mkdtemp(join(tmpdir(), 'invictus-check-'));
    let database, version, writes = 0, reject = false;
    const env = {
      INVICTUS_GATEWAY: key,
      BUCKET: {
        async head() { return database ? { etag: version } : null; },
        async get() { return database ? { body: database, size: database.length, etag: version } : null; },
        async put(name, body, { onlyIf }) {
          const bytes = Buffer.from(await new Response(body).arrayBuffer());
          assert.equal(name, 'invictus/checkpoint-v1.zip');
          if (version) assert.equal(onlyIf.get('if-match'), '"' + version + '"');
          else assert.equal(onlyIf.get('if-none-match'), '*');
          if (reject) return null;
          database = bytes;
          version = sha256(bytes);
          writes++;
          return { etag: version };
        },
      },
    };
    const http = globalThis.fetch;
    let backend, child, cookie = '', csrf = '';
    globalThis.assets = {}; // Provided by the static asset bundle in a deployed Site.
    globalThis.fetch = (target, init) => {
      const url = new URL(target);
      assert.equal(url.origin, 'https://appsail.invalid');
      return http(backend + url.pathname + url.search, { ...init, duplex: 'half' });
    };
    const server = createServer(async (req, res) => {
      try {
        const result = await worker.fetch(new Request(base + req.url, {
          method: req.method, headers: req.headers, duplex: 'half',
          body: ['GET', 'HEAD'].includes(req.method) ? null : req,
        }), env);
        const headers = Object.fromEntries(result.headers);
        for (const name of ['content-encoding', 'content-length', 'transfer-encoding']) delete headers[name];
        if (headers['set-cookie']) headers['set-cookie'] = result.headers.getSetCookie();
        const body = Buffer.from(await result.arrayBuffer());
        res.writeHead(result.status, headers).end(body);
      } catch (error) {
        t.diagnostic('Worker error ' + error.name);
        res.writeHead(500).end();
      }
    });
    async function stop() {
      if (child && child.exitCode === null && child.signalCode === null) {
        const exited = once(child, 'exit');
        child.kill();
        await exited;
      }
    }
    t.after(async () => {
      await stop();
      server.close();
      server.closeAllConnections();
      globalThis.fetch = http;
      delete globalThis.assets;
      await rm(local, { recursive: true, force: true, maxRetries: 3 });
    });
    server.listen(0, '127.0.0.1');
    await once(server, 'listening');
    const base = 'http://127.0.0.1:' + server.address().port;

    async function start() {
      const system = Object.fromEntries(Object.entries(process.env).filter(([name]) =>
        /^(path|java_home|systemroot|windir|pathext|lang|home|userprofile)$/i.test(name)));
      const work = await mkdtemp(join(local, 'instance-'));
      child = spawn('java', ['-XX:TieredStopAtLevel=1', '-Xmx216m', '-Djava.io.tmpdir=' + work, '-jar', jar], {
        cwd: work, windowsHide: true, env: {
          ...system, TMPDIR: work, TEMP: work, TMP: work,
          SERVER_ADDRESS: '127.0.0.1', X_ZOHO_CATALYST_LISTEN_PORT: '0',
          INVICTUS_SITE_ORIGIN: base, INVICTUS_SITE_KEY_DIGEST: sha256(key),
          INVICTUS_ADMIN_EMAIL: 'host@example.test', INVICTUS_ADMIN_PASSWORD: randomBytes(20).toString('hex'),
        },
      });
      let log = '';
      child.stdout.on('data', data => { log += data; });
      child.stderr.on('data', data => { log += data; });
      await once(child, 'spawn');
      for (let i = 0; i < 200; i++) {
        assert.equal(child.exitCode, null, 'Java stopped before serving requests');
        const port = log.match(/Tomcat started on port (\d+)/)?.[1];
        if (port && log.includes('Started InvictusApplication')) {
          backend = 'http://127.0.0.1:' + port;
          const direct = await http(backend + '/explore', { redirect: 'manual' });
          assert.equal(direct.status, 302);
          assert.equal(direct.headers.get('location'), base + '/explore');
          const first = await http(base + '/explore');
          const body = await first.text();
          if (first.status === 200) {
            assert.match(body, /id="explore-payload"/);
            return;
          }
          assert.equal(first.status, 503);
        }
        await delay(200);
      }
      assert.fail('Java did not become ready on the loopback interface');
    }
    function payload(html, name) {
      const value = html.match(new RegExp('id="' + name + '-payload" value="([^"]+)"'))?.[1];
      if (value) return JSON.parse(value.replaceAll('&quot;', '"').replaceAll('&#39;', "'")
        .replaceAll('&lt;', '<').replaceAll('&gt;', '>').replaceAll('&amp;', '&'));
    }
    async function request(path, form, expected = 200) {
      const res = await http(base + path, {
        method: form ? 'POST' : 'GET', redirect: 'manual', signal: AbortSignal.timeout(25000),
        headers: { cookie, 'x-csrf-token': csrf }, body: form ? new URLSearchParams(form) : undefined,
      });
      const body = await res.text();
      assert.equal(res.status, expected, path);
      assert.ok(!body.includes(key) && !body.includes('data-tour'));
      for (const name of ['x-invictus-storage', 'x-invictus-gateway', 'x-invictus-version']) {
        assert.equal(res.headers.has(name), false);
      }
      for (const value of res.headers.getSetCookie()) {
        if (value.startsWith('JSESSIONID=')) cookie = value.split(';')[0];
      }
      csrf = payload(body, 'shell')?.csrf || body.match(/name="_csrf" value="([^"]+)"/)?.[1] || csrf;
      return body;
    }
    async function signIn() {
      cookie = csrf = '';
      await request('/login');
      await request('/login', { email, password, next: '/explore' }, 303);
      return payload(await request('/explore/code'), 'explore');
    }
    await request('/_invictus/state', null, 404);
    await request('/explore', null, 503);
    assert.equal(writes, 0);
    env.INVICTUS_INITIALIZE_EMPTY = '1';
    await start();
    delete env.INVICTUS_INITIALIZE_EMPTY;
    // Exercise sign-up on a restored database as well as the first boot.
    await stop();
    await start();
    await request('/register?next=/explore');
    await request('/register', { email, password, name: 'Test Participant', next: '/explore' }, 303);
    const board = payload(await request('/explore'), 'explore');
    assert.equal(board.profile.name, 'Test Participant');
    assert.equal(board.listings.length, 0);
    assert.equal(board.checkoutMode, 'Off');
    await request('/explore/save', { key: 'lab-design', save: 'true' });
    const result = JSON.parse(await request('/explore/run', {
      source: 'function solve(input){let n=0,m=0;for(const x of input){n+=x;m=Math.max(n,m)}return m}',
      task: 'peak', submit: 'true',
    }));
    assert.equal(result.accepted, true);
    const confirmed = writes;
    await stop();
    await start();
    assert.equal(payload(await request('/explore'), 'shell').user, null);
    const restored = await signIn();
    assert.equal(restored.profile.name, 'Test Participant');
    assert.ok(restored.saved.includes('lab-design'));
    assert.ok(restored.solutions.some(s => s.key === 'peak' && s.solved));
    assert.equal(writes, confirmed, 'Read requests must not replace a checkpoint');
    reject = true;
    await request('/explore/save', { key: 'lab-java', save: 'true' }, 503);
    reject = false;
    const latest = await signIn();
    assert.ok(latest.saved.includes('lab-design') && !latest.saved.includes('lab-java'));
  });
