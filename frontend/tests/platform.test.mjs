import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fork } from 'node:child_process';
import { createServer } from 'node:http';
import { once } from 'node:events';
import { chromium, webkit } from 'playwright-core';
import { readFile } from 'node:fs/promises';

async function launch(t) {
  // Optionally run against an already running disposable local preview.
  if (process.env.INVICTUS_TEST_PREVIEW) {
    const [_, url, , , line] = (await readFile(process.env.INVICTUS_TEST_PREVIEW, 'utf8'))
      .trim()
      .split(/\r?\n/);
    assert.match(url, /^http:\/\/127\.0\.0\.1:\d+\/explore$/);
    return { base: new URL(url).origin, password: line.split(/\s+/).at(-1) };
  }
  const env = { ...process.env };
  if (process.env.INVICTUS_TEST_LOCAL_COACH !== 'yes') {
    const coach = createServer(async (req, res) => {
      let raw = '';
      for await (const chunk of req) raw += chunk;
      const data = JSON.parse(raw);
      const { answer } = JSON.parse(data.messages.at(-1).content);
      const content = JSON.stringify({
        feedback: 'Feedback for ' + answer.slice(0, 30),
        question: 'Which trade-offs did you consider?',
      });
      res.setHeader('content-type', 'application/json');
      res.end(JSON.stringify({ choices: [{ message: { content } }] }));
    }).listen(0, '127.0.0.1');
    await once(coach, 'listening');
    t.after(() => coach.close());
    env.INVICTUS_AI_URL = 'http://127.0.0.1:' + coach.address().port + '/v1/chat/completions';
    env.INVICTUS_AI_KEY = 'test';
  } else assert.match(env.INVICTUS_AI_URL, /^http:\/\/127\.0\.0\.1:\d+\//);
  const app = fork(new URL('../scripts/preview.mjs', import.meta.url), [], {
    env,
    windowsHide: true,
    silent: true,
  });
  app.stderr.pipe(process.stderr);
  t.after(() => {
    if (app.connected) app.send('stop');
  });
  return new Promise((resolve, reject) => {
    app.once('message', resolve);
    app.once('exit', () => reject(Error('Preview failed to start')));
    app.once('error', reject);
  });
}

test('Invictus platform from both sides of the hiring flow', { timeout: 260000 }, async (t) => {
  const { base, password, token } = await launch(t);
  const engine = process.env.UI_BROWSER === 'webkit' ? webkit : chromium;
  const browser = await engine.launch();
  t.after(() => browser.close());
  const errors = [];
  async function account(name, width) {
    const p = await browser.newPage({
      baseURL: base,
      viewport: { width, height: 890 },
      reducedMotion: 'reduce',
      colorScheme: width < 500 ? 'dark' : 'light',
    });
    p.setDefaultTimeout(12000);
    p.on('pageerror', (e) => errors.push(e.message));
    p.on('console', (m) => {
      if (/content security policy/i.test(m.text())) errors.push(m.text());
    });
    p.on('dialog', (d) => d.accept());
    p.on('response', async (r) => {
      if (r.status() >= 400 && r.url().includes('/explore/'))
        console.log(r.url(), r.status(), (await r.text()).slice(0, 185));
    });
    await p.goto('/login?next=/explore');
    await p.locator('[name=email]').fill(name + '@example.test');
    await p.locator('[name=password]').fill(password);
    await p.locator('.auth-submit').click();
    await p.locator('.xp').waitFor();
    return p;
  }
  async function fit(p) {
    assert.ok(
      await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      'overflow ' + p.url(),
    );
  }
  async function go(p, path) {
    await p.goto('/explore/' + path);
    await p.locator('.xp').waitFor();
    await fit(p);
  }
  const button = (p, name) => p.getByRole('button', { name, exact: true });
  const submit = async (p, name, timeout = 12000) => {
    await Promise.all([
      p.waitForEvent('domcontentloaded', { timeout }),
      (typeof name === 'string' ? button(p, name) : name).click(),
    ]);
    await p.locator('.xp').waitFor();
    await fit(p);
  };
  const board = async (p) => JSON.parse(await p.locator('#explore-payload').inputValue());
  const a = await account('maya', 390),
    h = await account('host', 1400);
  if (process.env.INVICTUS_TEST_SHOTS) {
    await go(a, 'learn');
    await a.screenshot({ path: '../target/learn-mobile.png' });
    await a.setViewportSize({ width: 1440, height: 930 });
    await go(a, 'code');
    await a.screenshot({ path: '../target/code-desktop.png' });
    await go(a, 'interview');
    await a.screenshot({ path: '../target/coach-desktop.png' });
    await a.setViewportSize({ width: 390, height: 890 });
  }
  await t.test('JavaScript limits, hidden tests and application prerequisite', async () => {
    await go(a, 'item/job-3');
    assert.equal(await button(a, 'Submit application').count(), 0);
    await go(a, 'code/peak');
    const challenges = a.locator('.xp-problems a');
    assert.equal(await challenges.count(), 3);
    assert.ok(
      await challenges.evaluateAll((links) =>
        links.every(
          (link) =>
            link.scrollWidth <= link.clientWidth + 1 && link.getBoundingClientRect().right <= innerWidth,
        ),
      ),
      'Challenge labels must fit on mobile',
    );
    const editor = a.getByLabel('JavaScript solution');
    await editor.fill('function solve(input){while(true){}}');
    await button(a, 'Run examples').click();
    await a.getByText('Time limit exceeded').first().waitFor();
    await editor.fill('function solve(input){return 0}');
    await button(a, 'Submit solution').click();
    await a.getByText(/Try again ·/).waitFor();
    await editor.fill(
      'function solve(input){ let sum=0,peak=0; for(const n of input) peak=Math.max(peak,sum+=n);return peak }',
    );
    await button(a, 'Submit solution').click();
    await a.getByText(/Challenge passed · 5\/5/).waitFor();
    await a.getByText('Try custom input').click();
    await a.getByLabel('Custom input').fill('4,-2,3');
    await button(a, 'Run custom case').click();
    await a.getByText('Returned 5', { exact: true }).waitFor();
    await go(a, 'item/job-3');
    await a.locator('[name=pitch]').fill('I designed a queue for a campus ticketing application.');
    await submit(a, 'Submit application');
    await go(h, 'studio/3');
    assert.equal((await board(h)).pipeline[0].email, '');
    for (const stage of ['Shortlisted', 'Interview']) {
      await h.locator('select[name=next]').selectOption(stage);
      await h.locator('textarea[name=note]').fill('Please share a project example.');
      await submit(h, h.locator('article form button'));
    }
  });
  await t.test('AI follow-ups, opt-in sharing, host view and revocation', async () => {
    await go(a, 'interview?listing=3');
    await submit(a, 'Start interview');
    for (const answer of [
      'I owned the campus ticket queue. I replaced polling with a stream to reduce database traffic during enrollment.',
      'I chose server sent events over web sockets because updates flowed one way. I retained polling for older clients.',
      'I ran a load test with 500 concurrent students and compared query rates, latency and reconnects against the old version.',
    ]) {
      await a.getByLabel('Your answer').fill(answer);
      await submit(a, 'Submit answer', 65000);
    }
    const session = (await board(a)).interviews.find((i) => String(i.id) === a.url().split('/').at(-1));
    assert.ok(session.turns.every((t) => t.feedback?.length && t.question?.length));
    if (process.env.INVICTUS_TEST_SHOTS)
      console.log('Model sample', session.turns[0].feedback, session.turns[1].question);
    await go(h, 'studio/3');
    assert.equal((await board(h)).interviews.length, 0);
    await submit(a, 'Share answers with host');
    await go(h, 'studio/3');
    const shared = (await board(h)).interviews;
    assert.equal(shared.length, 1);
    assert.equal(shared[0].turns.length, 3);
    assert.ok(shared[0].turns.every((t) => t.answer && !t.feedback));
    await submit(a, 'Revoke access');
    await go(h, 'studio/3');
    assert.equal((await board(h)).interviews.length, 0);
    await submit(a, 'Delete interview');
  });
  await t.test('Consent, activity counts and private manual review', async () => {
    await go(a, 'item/job-5');
    assert.ok(await button(a, 'Start timed assessment').isDisabled());
    await a.getByLabel(/I consent/).check();
    await submit(a, 'Start timed assessment');
    await a.getByText(/Browser proctoring active/).waitFor();
    const [signal] = await Promise.all([
      a.waitForResponse(
        (r) => r.url().endsWith('/explore/signal') && r.request().postData()?.includes('kind=paste'),
      ),
      a.evaluate(() => document.dispatchEvent(new Event('paste'))),
    ]);
    assert.ok(signal.ok());
    await a.getByLabel('Explain each error in text').check();
    await a.getByLabel('Keep the draft and offer retry').check();
    await submit(a, 'Submit final answers');
    await a.locator('[name=pitch]').fill('I made an accessible travel app.');
    await submit(a, 'Submit application');
    await go(h, 'studio/5');
    assert.equal((await board(h)).reports[0].pastes, 1);
    await h.locator('summary').filter({ hasText: 'Proctoring' }).click();
    await h.getByLabel('Internal review note').fill('Reviewed in context.');
    await submit(h, 'Save review');
    assert.equal((await board(h)).reports[0].note, 'Reviewed in context.');
    await go(a, 'item/job-5');
    assert.ok(!(await board(a)).reports);
  });
  await t.test('Checkout hold, release, verified payment and full refund', async () => {
    await go(a, 'item/job-2');
    await button(a, 'Pay ₹499').click();
    await button(a, 'Return to Invictus').click();
    await button(a, 'Resume checkout').waitFor();
    // A success URL on its own cannot confirm an unpaid reservation.
    await a.goto('/explore/item/job-2?checkout=return');
    await a.waitForURL(base + '/explore/item/job-2');
    await button(a, 'Resume checkout').waitFor();
    assert.equal((await board(a)).receipts[0].state, 'Pending');
    assert.ok(!(await board(a)).applications.find((x) => x.listing === 2).meeting);
    await go(h, 'studio/2');
    assert.equal((await board(h)).pipeline[0].stage, 'Payment pending');
    await submit(a, 'Release seat');
    await button(a, 'Pay ₹499').click();
    await button(a, 'Simulate payment').click();
    await a.getByText('Join session', { exact: true }).waitFor();
    assert.equal((await board(a)).receipts[0].state, 'Paid');
    await submit(a, 'Cancel booking');
    await go(a, 'activity');
    if ((await board(a)).receipts[0].state === 'Refund pending') await submit(a, 'Check refund');
    assert.equal((await board(a)).receipts[0].state, 'Refunded');
    await go(h, 'studio/2');
    assert.equal((await board(h)).receipts[0].state, 'Refunded');
  });
  await t.test('Signed delivery, Slack and access control', async () => {
    await go(h, 'integrations');
    const c = (await board(h)).integrations;
    for (const channel of ['Slack', 'ATS'])
      assert.ok(c.deliveries.some((d) => d.channel === channel && d.state === 'Sent' && d.status === 200));
    await go(a, 'integrations');
    assert.equal((await board(a)).integrations, undefined);
    const url = base + '/explore/api/events?after=1';
    assert.equal((await fetch(url)).status, 401);
    if (token) {
      const feed = await (await fetch(url, { headers: { Authorization: 'Bearer ' + token } })).json();
      assert.ok(feed.length > 5 && feed.every((e) => e.id > 1 && !e.email && !e.answer && !e.name));
    }
  });
  assert.deepEqual(errors, []);
});
