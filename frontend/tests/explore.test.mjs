import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { chromium, webkit } from 'playwright-core';

const email = 'host@example.test',
  password = randomUUID();
async function start(t) {
  const app = spawn(
    'java',
    [
      '-jar',
      process.env.INVICTUS_TEST_JAR || '../target/invictus-1.0.0.jar',
      '--server.address=127.0.0.1',
      '--server.port=0',
      '--server.servlet.session.cookie.secure=false',
      '--invictus.ai.url=',
      '--invictus.stripe.key=',
      '--invictus.connect.ats=',
      '--invictus.connect.slack=',
      '--invictus.connect.token=',
      '--spring.datasource.url=jdbc:h2:mem:exploreTest;DB_CLOSE_DELAY=-1',
    ],
    {
      env: { ...process.env, INVICTUS_ADMIN_EMAIL: email, INVICTUS_ADMIN_PASSWORD: password },
      windowsHide: true,
    },
  );
  t.after(() => app.kill());
  app.stderr.pipe(process.stderr);
  return new Promise((resolve, reject) => {
    let log = '';
    app.on('error', reject);
    app.on('exit', () => reject(Error(log)));
    app.stdout.on('data', (buf) => {
      log += buf;
      if (String(buf).includes('ERROR')) console.error(String(buf).slice(0, 3000));
      const port = log.match(/Tomcat started on port (\d+)/)?.[1];
      if (port && log.includes('Started InvictusApplication')) resolve('http://127.0.0.1:' + port);
    });
  });
}

test('Explore, screening, bookings, showcase and teammate inbox', { timeout: 140000 }, async (t) => {
  const baseURL = await start(t);
  const engine = process.env.UI_BROWSER === 'webkit' ? webkit : chromium;
  const browser = await engine.launch();
  t.after(() => browser.close());
  const errors = [];
  const open = async (width) => {
    const p = await browser.newPage({
      baseURL,
      viewport: { width, height: 900 },
      reducedMotion: 'reduce',
      colorScheme: width < 500 ? 'dark' : 'light',
    });
    p.setDefaultTimeout(8500);
    p.on('pageerror', (e) => errors.push(e.message));
    p.on('console', (msg) => {
      if (/content security policy/i.test(msg.text())) errors.push(msg.text());
    });
    p.on('dialog', (d) => d.accept());
    p.on('response', async (res) => {
      if (res.status() >= 400 && res.url().includes('/explore'))
        console.log(res.url(), res.status(), (await res.text()).slice(0, 240));
    });
    return p;
  };
  const btn = (p, name) => p.getByRole('button', { name, exact: true });
  const fill = async (p, values) => {
    for (const [name, value] of Object.entries(values)) await p.locator('[name="' + name + '"]').fill(value);
  };
  async function go(p, path) {
    const r = await p.goto(path);
    assert.equal(r.status(), 200, path);
    if (path.startsWith('/explore')) await p.locator('.xp').waitFor();
    await fits(p);
  }
  async function fits(p) {
    assert.ok(
      await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
      'horizontal overflow at ' + p.url(),
    );
  }
  async function submit(p, locator) {
    await Promise.all([p.waitForEvent('domcontentloaded'), locator.click()]);
  }
  const admin = await open(1400),
    a = await open(390),
    b = await open(1024);
  await go(admin, '/login?next=/explore/studio');
  await fill(admin, { email, password });
  await submit(admin, admin.locator('.auth-submit'));
  await btn(admin, 'New opportunity').click();
  await fill(admin, {
    title: 'Data analyst',
    company: 'Test Lab',
    skills: 'SQL, Analytics',
    eligibility: 'Open to all',
    closesAt: new Date().getFullYear() + 1 + '-03-12T09:00',
    description: 'Build the reporting dashboard.',
  });
  await admin.selectOption('[name=assessment]', 'sql');
  await admin.check('[name=blind]');
  await admin.getByLabel('Require a timed assessment').check();
  await fill(admin, { prompt0: 'Which value is even?', 'option0-0': '7', 'option0-1': '8', 'option0-2': '9' });
  await admin.selectOption('[name=answer0]', '1');
  await submit(admin, btn(admin, 'Publish opportunity'));
  await admin.waitForURL('**/explore/studio/1');
  await go(a, '/explore');
  assert.equal(await a.locator('.workspace header .theme-switch').count(), 0);
  const theme = a.locator('.phone-dock .dock-theme');
  await theme.click({ delay: 600 });
  await a.locator('#dock-appearance:popover-open').waitFor();
  await a.locator('label[for=theme-light]').click();
  await a.locator('html[data-theme=light]').waitFor();
  await a.keyboard.press('Escape');
  await theme.click();
  await a.locator('html[data-theme=dark]').waitFor();
  const colors = [];
  for (const palette of ['Ocean', 'Pastel', 'Sage', 'Mono']) {
    await a.getByRole('button', { name: 'Colour palette' }).click();
    await a.getByRole('menuitemradio', { name: palette }).click();
    colors.push(await a.evaluate(() => [
      getComputedStyle(document.querySelector('.xp-hero em')).color,
      getComputedStyle(document.querySelector('.xp-search button')).backgroundColor,
      getComputedStyle(document.querySelector('.xp-knot ellipse')).stroke,
      getComputedStyle(document.querySelector('.xp-cover')).backgroundColor,
    ]));
  }
  for (let i = 0; i < colors[0].length; i++) {
    assert.equal(new Set(colors.map((row) => row[i])).size, 4, 'Each palette must recolor surface ' + i);
  }
  await a.getByLabel('Search opportunities').fill('Data analyst');
  assert.equal(await a.locator('.xp-card').count(), 1);
  await a.locator('.xp-card h3 a').click();
  await a.locator('.xp a[href^="/register"]').last().click();
  async function register(p, name) {
    await fill(p, { name, email: name + '@example.org', password });
    await submit(p, p.locator('.auth-submit'));
    await p.locator('.xp').waitFor();
  }
  await register(a, 'Jamie');
  assert.ok(a.url().endsWith('/explore/item/job-1'));
  await btn(a, 'Save Data analyst').click();
  await btn(a, 'Unsave Data analyst').waitFor();
  await a.getByText('Start skill check').click();
  for (const [i, v] of [1, 0, 2].entries()) await a.check('[name=question' + i + '][value="' + v + '"]');
  await btn(a, 'Check answers').click();
  await a.getByText('3/3 · Badge earned').waitFor();
  await go(a, '/explore/item/job-1');
  assert.ok(!(await a.locator('#explore-payload').inputValue()).includes('Which value is even?'));
  await submit(a, btn(a, 'Start timed assessment'));
  await a.getByText('1. Which value is even?').waitFor();
  assert.ok(!(await a.locator('#explore-payload').inputValue()).includes('"correct"'));
  await a.check('[name=q0][value="1"]');
  await submit(a, btn(a, 'Submit final answers'));
  await a.getByText('Score 1/1 · Passed').waitFor();
  await fill(a, { pitch: 'Here is a dashboard', link: 'https://example.org/dashboard' });
  await submit(a, btn(a, 'Submit application'));
  await a.getByText('Applied', { exact: true }).waitFor();
  await go(admin, '/explore/studio/1');
  await admin.getByText('Candidate #1').waitFor();
  assert.ok(!(await admin.locator('#explore-payload').inputValue()).includes('jamie@example.org'));
  await submit(admin, btn(admin, 'Shortlist'));
  await admin.getByText('jamie@example.org').waitFor();
  await admin.selectOption('[name=next]', 'Offered');
  await fill(admin, { note: 'Can you start in July?' });
  await submit(admin, btn(admin, 'Make offer'));
  await go(a, '/explore/activity');
  await submit(a, btn(a, 'Accept offer'));
  await a.locator('article.xp-box').getByText('Accepted', { exact: true }).waitFor();
  await fill(a, { keyword: 'Data' });
  await submit(a, btn(a, 'Create alert'));
  await btn(a, 'Remove alert data').waitFor();
  await go(admin, '/explore/studio');
  await btn(admin, 'New opportunity').click();
  await admin.selectOption('[name=kind]', 'Mentorship');
  await fill(admin, {
    title: 'Data clinic',
    company: 'Test Lab',
    skills: 'SQL',
    eligibility: 'All',
    closesAt: new Date().getFullYear() + 1 + '-03-12T08:00',
    startsAt: new Date().getFullYear() + 1 + '-03-12T09:00',
    meeting: 'https://example.org/private-room',
    description: 'Review your work.',
  });
  await submit(admin, btn(admin, 'Publish opportunity'));
  await go(a, '/explore/inbox');
  await a.getByText(/New match · Data clinic/).waitFor();
  await go(b, '/explore/item/job-2');
  assert.ok(!(await b.content()).includes('private-room'));
  await go(a, '/explore/item/job-2');
  await submit(a, btn(a, 'Confirm booking'));
  await a.getByText('Join session').waitFor();
  await submit(a, btn(a, 'Cancel booking'));
  assert.ok(!(await a.content()).includes('private-room'));
  await go(b, '/register?next=/explore/profile');
  await register(b, 'Lee');
  for (const [p, skill] of [
    [a, 'SQL'],
    [b, 'Design'],
  ]) {
    await go(p, '/explore/profile');
    await fill(p, { headline: 'Builder', skills: skill });
    await p.check('[name=discoverable]');
    await submit(p, btn(p, 'Save profile'));
    await p.getByText('Builder', { exact: true }).waitFor();
  }
  await go(admin, '/explore/people');
  await admin.locator('article').filter({ hasText: 'Lee' }).getByText('View & invite').click();
  await btn(admin, 'Send invitation').click();
  await admin.getByText('Invitation sent').waitFor();
  await go(b, '/explore/inbox');
  await b.getByText(/invited you to respond/).waitFor();
  await go(a, '/explore/item/brief-night');
  await fill(a, { title: 'Bus locator', summary: 'Offline routes', link: 'https://example.org/route' });
  await a.check('[name=shared]');
  await submit(a, btn(a, 'Save project'));
  await go(b, '/explore/showcase');
  await submit(b, btn(b, '0 Like'));
  await btn(b, '1 Liked').waitFor();
  await go(b, '/explore/people');
  await b.getByLabel('Skills needed for your team').fill('SQL, Design, Research');
  await b.getByText('2 of 3 skills covered').waitFor();
  await b.getByText('Still needed · Research').waitFor();
  await b.getByText('View profile').click();
  await fill(b, { intro: 'Would you like to collaborate?' });
  await submit(b, btn(b, 'Send request'));
  await go(a, '/explore/inbox');
  await submit(a, btn(a, 'Accept'));
  await fill(a, { text: 'Private test reply' });
  await submit(a, btn(a, 'Send message'));
  await go(b, '/explore/inbox');
  await b.getByText('Open chat', { exact: true }).click();
  await b.getByText('Private test reply').waitFor();
  for (const width of [320, 430, 768, 1360]) {
    await a.setViewportSize({ width, height: 850 });
    for (const path of [
      '/explore',
      '/explore/people',
      '/explore/learn',
      '/explore/inbox',
      '/explore/activity',
      '/explore/showcase',
      '/explore/profile',
    ])
      await go(a, path);
  }
  assert.deepEqual(errors, []);
});
