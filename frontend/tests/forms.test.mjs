import { test } from 'node:test';
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { chromium, webkit } from 'playwright-core';

const email = 'admin@example.org';
const password = randomUUID();

async function startApp(t) {
  const app = spawn('java', ['-jar', process.env.INVICTUS_TEST_JAR || '../target/invictus-1.0.0.jar',
    '--server.port=0', '--server.address=127.0.0.1', '--server.servlet.session.cookie.secure=false',
    '--spring.datasource.url=jdbc:h2:mem:browser;DB_CLOSE_DELAY=-1'], {
    windowsHide: true, env: { ...process.env, INVICTUS_ADMIN_EMAIL: email, INVICTUS_ADMIN_PASSWORD: password },
  });
  t.after(() => app.kill());
  app.stderr.pipe(process.stderr);
  return new Promise((resolve, reject) => {
    let output = '';
    app.on('error', reject);
    app.on('exit', () => reject(Error(output)));
    app.stdout.on('data', data => {
      output += data;
      const port = output.match(/Tomcat started on port (\d+)/)?.[1];
      if (port && output.includes('Started InvictusApplication')) resolve('http://127.0.0.1:' + port);
    });
  });
}

const field = (id, type, extra = {}) => ({ id, type, label: id, required: true, ...extra });
const schema = [
  field('Profile', 'SECTION'),
  field('Name', 'SHORT_TEXT'),
  field('Interests', 'CHECKBOXES', { options: ['Design', 'Code'], allowOther: true, minLength: 2, maxLength: 2 }),
  field('Details', 'PARAGRAPH', { condition: { fieldId: 'Interests', operator: 'EQUALS', value: 'Design' } }),
  field('Contact', 'EMAIL'),
  field('Phone', 'PHONE'),
  field('Site', 'URL'),
  field('Points', 'NUMBER', { minNumber: 0.5, maxNumber: 10 }),
  field('Day', 'DATE'),
  field('Time', 'TIME'),
  field('Level', 'LINEAR_SCALE'),
  field('Course', 'DROPDOWN', { options: ['IT', 'CS'] }),
  field('Track', 'SINGLE_CHOICE', { options: ['Apps', 'Web'] }),
  field('Consent', 'AGREEMENT'),
  field('Deck', 'FILE_UPLOAD'),
];

test('Form studio, registration, team intake and campus signups', { timeout: 120000 }, async t => {
  const baseURL = await startApp(t);
  const engine = process.env.UI_BROWSER === 'webkit' ? webkit : chromium;
  const browser = await engine.launch();
  t.after(() => browser.close());
  const errors = [];
  async function open(width) {
    const page = await browser.newPage({ baseURL, viewport: { width, height: 850 }, colorScheme: 'dark' });
    page.setDefaultTimeout(6000);
    page.on('pageerror', e => errors.push(e.message));
    page.on('console', e => { if (/Content Security Policy/.test(e.text())) errors.push(e.text()); });
    return page;
  }
  const fits = async page => assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), page.url());
  const enter = async (page, values) => {
    for (const [name, value] of Object.entries(values)) await page.locator('[name="' + name + '"]').fill(value);
  };
  const submit = async (page, selector) => {
    const navigated = page.waitForEvent('domcontentloaded');
    await page.locator(selector).click();
    await navigated;
  };
  const admin = await open(1340);
  await admin.goto('/login');
  await enter(admin, { email, password });
  await submit(admin, '.auth-submit');

  async function importFields(tab, fields) {
    await admin.goto('/organiser/forms?tab=' + tab);
    await admin.getByText('Import / export', { exact: true }).click();
    const json = admin.getByLabel('Form definition JSON');
    await json.fill(JSON.stringify(fields));
    await admin.getByText('Load JSON into builder').click();
    assert.equal(await admin.locator('.fb-list .fb-card').count(), fields.length);
    await admin.getByText('Preview', { exact: true }).click();
  }
  await importFields('registration', schema);
  const imported = admin.getByLabel('Form definition JSON');
  const cycle = field('Cycle', 'SHORT_TEXT', { condition: { fieldId: 'Cycle', operator: 'NOT_EMPTY', value: '' } });
  await imported.fill(JSON.stringify([cycle]));
  await admin.getByText('Load JSON into builder').click();
  await admin.getByText(/circular dependency/).waitFor();
  const preview = admin.locator('.fb-preview');
  const details = preview.locator('[data-field-id=Details]');
  assert.ok(await details.isHidden());
  await preview.getByText('Design', { exact: true }).click();
  assert.ok(await details.isVisible());
  await preview.getByText('Other (please specify)').click();
  await preview.getByLabel('Specify your answer').fill('Art');
  await preview.locator('input[type=email]').fill('invalid');
  await submit(admin, 'form[action$="/registration"] > button');
  await admin.getByText('Hackathon form saved.').waitFor();
  await importFields('team', [field('Name', 'SHORT_TEXT')]);
  await submit(admin, 'form[action$="/team"] > button');
  const student = await open(360);
  await student.goto('/');
  await student.locator('.phone-dock .dock-theme').click();
  await student.waitForSelector('html[data-theme=light]');
  await student.goto('/register');
  assert.equal(await student.locator('html').getAttribute('data-theme'), 'light');
  await student.emulateMedia({ reducedMotion: 'reduce' });
  await student.locator('label[for=theme-dark]').click();
  assert.equal(await student.locator('html').getAttribute('data-theme'), 'dark');
  await fits(student);
  await enter(student, { name: 'Sample Student', email, password, skills: 'Java', cf_Name: 'Personal answer',
    cf_Contact: 'sample@example.org', cf_Phone: '+91 9876543210', cf_Site: 'https://example.org',
    cf_Points: '4.5', cf_Day: '2030-01-01', cf_Time: '10:30' });
  const first = student.locator('[name=cf_Interests]').first();
  await first.check();
  assert.equal(await first.evaluate(el => el.validity.valid), false);
  await student.locator('[name=cf_Interests][value=__other__]').check();
  await enter(student, { cf_other_Interests: 'Art', cf_Details: 'Designing interfaces' });
  await student.locator('[name=cf_Course]').selectOption('CS');
  await student.locator('[name=cf_Track]').first().check();
  await student.locator('.scale-chip').first().click();
  await student.locator('[name=cf_Consent]').check();
  const file = student.locator('[name=cf_Deck]');
  await file.setInputFiles({ name: 'wrong.txt', mimeType: 'text/plain', buffer: Buffer.from('test') });
  assert.equal(await file.evaluate(el => el.validity.valid), false);
  await file.setInputFiles({ name: 'slides.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4\n%%EOF') });
  await student.getByLabel('Add a teammate place').click();
  await enter(student, { teamName: 'Test Team', track: 'Cloud', team_cf_Name: 'Team answer' });
  await student.getByLabel('Remove a teammate place').click();
  assert.ok(await student.locator('[name=team_cf_Name]').isDisabled());
  await student.getByLabel('Add a teammate place').click();
  await fits(student);
  await student.check('[name=inviteOnly]');
  await student.click('.auth-submit');
  await student.locator('.form-error:visible').waitFor();
  assert.equal(await file.evaluate(el => el.files[0].name), 'slides.pdf');
  await enter(student, { email: 'student@example.org' });
  await submit(student, '.auth-submit');
  await student.getByText('Personal answer', { exact: true }).first().waitFor();
  await student.locator('a[href$="/intake"]').first().click();
  await student.getByText('Team answer', { exact: true }).first().waitFor();
  await fits(student);

  const teamId = new URL(student.url()).pathname.split('/')[2];
  const guest = await open(390);
  await guest.goto('/teams');
  const folder = guest.locator('.team-folder-link[href="/teams/' + teamId + '"]');
  await folder.locator('.folder-document').first().waitFor();
  await folder.focus();
  await folder.locator('.folder-stack[data-expanded=true]').waitFor();
  if (process.env.INVICTUS_SCREENSHOTS) {
    await guest.waitForTimeout(500);
    await guest.screenshot({ path: '../target/folder-focused.png' });
  }
  await fits(guest);
  await folder.press('Enter');
  await guest.locator('.team-folder-open .folder-stack[data-expanded=true]').waitFor();
  await fits(guest);
  await guest.goto('/');
  await guest.locator('.cb-activity').waitFor();
  assert.equal(await guest.locator('.cb-readout b').textContent(), '1');
  if (process.env.INVICTUS_SCREENSHOTS) {
    await guest.waitForTimeout(1100);
    await guest.screenshot({ path: '../target/registered.png', fullPage: true });
  }
  await guest.getByRole('group', {name:'Activity type'}).getByText('Check-ins').click();
  assert.equal(await guest.locator('.cb-readout b').textContent(), '0');
  await guest.getByRole('group', {name:'Progress metric'}).getByText('Check-ins').click();
  await guest.getByRole('heading', {name:'Attendance'}).waitFor();
  await fits(guest);
  await guest.goto('/register?team=' + teamId);
  await guest.locator('input[name=inviteCode]:required').waitFor();
  assert.equal(await guest.locator('[name=team]').inputValue(), teamId);
  assert.ok(await guest.locator('[name=team_cf_Name]').isDisabled());
  await admin.goto('/organiser/events/new');
  await admin.locator('.date-wheel-trigger').first().click();
  const year = admin.getByRole('spinbutton', { name: 'Year' });
  await year.press('ArrowDown');
  const scrollYear = stamp => year.evaluate((el, stamp) => {
    const event = new WheelEvent('wheel', { deltaY: 10, cancelable: true });
    Object.defineProperty(event, 'timeStamp', { value: stamp });
    el.dispatchEvent(event);
  }, stamp);
  await scrollYear(1000);
  await admin.locator('[aria-label="Year"][aria-valuenow="2"]').waitFor();
  await scrollYear(1010);
  await admin.getByRole('spinbutton', { name: 'Month' }).focus();
  assert.equal(await year.getAttribute('aria-valuenow'), '2');
  await admin.getByText('Set date and time', { exact: true }).click();
  assert.ok(await admin.locator('[name=startsAt]').inputValue());
  await admin.locator('.invictus-selector button').first().click();
  await admin.getByText('Custom type', { exact: true }).first().click();
  await admin.fill('#event-category', 'Design sprint');
  await admin.locator('.invictus-selector button').first().click();
  await admin.getByText('Workshop', { exact: true }).first().click();
  assert.equal(await admin.inputValue('#event-category'), 'Workshop');
  assert.ok(await admin.locator('#event-category').isHidden());
  const day = new Date(Date.now() + 7 * 86400000).toISOString().slice(0, 10);
  await enter(admin, { title: 'Workshop Day', venue: 'Auditorium', description: 'Campus programme',
    startsAt: day + 'T10:00', endsAt: day + 'T09:00' });
  assert.ok(await admin.locator('[name=endsAt]').evaluate(el => !el.validity.valid));
  await enter(admin, { endsAt: day + 'T18:00' });
  await submit(admin, '.campus-form-panel form > button');
  const manage = new URL(admin.url()).pathname;
  await admin.goto(manage + '/activities/new');
  await enter(admin, { title: 'Drawing workshop', description: 'Bring a sketchbook.' });
  assert.ok(await admin.locator('[name=minTeamSize]').isHidden());
  await admin.locator('[name=participationMode]').selectOption('TEAM');
  await admin.locator('.fb-palette-btn').first().click();
  await admin.locator('.fb-card-body input').first().fill('College');
  await submit(admin, 'form[action$="/activities"] > button');
  await submit(admin, 'form[action$="/publish"] button');
  const link = await admin.locator('#public-event-link').getAttribute('href');
  await guest.goto(link);
  await guest.getByText('create a participant account', { exact: true }).click();
  assert.match(await guest.locator('[name=next]').inputValue(), /#activity-\d+$/);
  await guest.goto(link);
  await guest.getByText('Shareable form').click();
  const standalone = guest.url();
  await guest.getByText('Create account', { exact: true }).click();
  await enter(guest, { name: 'Guest Student', email: 'guest@example.org', password });
  await submit(guest, '.auth-submit');
  assert.equal(guest.url(), standalone);
  await student.goto(link);
  await enter(student, { teamName: 'Sketchers', teamMembers: 'Sam' });
  await student.locator('[data-field-type=SHORT_TEXT] input').fill('College A');
  await submit(student, 'form[action$="/join"] button');
  await student.locator('.pass-image').waitFor();
  assert.match(student.url(), /#activity-\d+$/);
  await fits(student);
  await student.getByText('Edit my registration', { exact: true }).click();
  await student.locator('[data-field-type=SHORT_TEXT] input').fill('College B');
  await submit(student, 'form[action$="/edit-response"] button');
  await student.getByText('College B', { exact: true }).first().waitFor();
  await admin.locator('a[href$="/roster"]').first().click();
  await admin.locator('[data-select-all]').check();
  assert.ok(await admin.locator('[name=participants]').first().isChecked());

  await student.goto('/teams/' + teamId);
  await student.locator('.roster-capacity').waitFor();
  assert.equal(await student.locator('.roster-capacity strong').textContent(), '1 of 2 places filled');
  await student.evaluate(() => Object.defineProperty(navigator, 'clipboard', {value:{writeText:async text=>{window.copied=text}},configurable:true}));
  await student.getByRole('button',{name:'Copy team link'}).click();
  await student.getByText('Team link copied.').waitFor();
  assert.equal(await student.evaluate(()=>window.copied),student.url());
  await student.evaluate(()=>Object.defineProperty(navigator,'clipboard',{value:undefined}));
  await student.getByRole('button',{name:'Copy team link'}).click();
  await student.getByText('Copy this page’s address to share your team.').waitFor();
  await fits(student);
  await guest.goto('/teams/' + teamId);
  await guest.locator('.roster-capacity').waitFor();
  assert.equal(await guest.locator('.roster-share').count(),0);
  await guest.goto('/events');
  await guest.getByLabel('Search campus events').waitFor();
  assert.equal(await guest.locator('.event-filter-chip').count(),0);
  await admin.goto('/organiser/events/new?type=Dance');
  await enter(admin,{title:'Dance Night',venue:'Ballroom',description:'Dance contest',startsAt: day + 'T15:00'});
  await admin.check('[name=setup]');
  await submit(admin,'.campus-form-panel form > button');
  await submit(admin,'form[action$="/activities"] > button');
  await submit(admin,'form[action$="/publish"] button');
  await guest.goto('/events');
  await guest.getByRole('button',{name:'Dance',exact:true}).click();
  assert.equal(await guest.locator('.campus-card:visible').count(),1);
  assert.equal(await guest.locator('.campus-card:visible h2').textContent(),'Dance Night');
  assert.equal(await guest.locator('.event-filter-count').textContent(),'1 event');
  await guest.getByRole('button',{name:'All events',exact:true}).click();
  assert.equal(await guest.locator('.campus-card:visible').count(),2);
  await fits(guest);
  await guest.getByLabel('Search campus events').fill('Ballroom');
  assert.equal(await guest.locator('.campus-card:visible h2').textContent(), 'Dance Night');
  await guest.getByLabel('Search campus events').fill('no such place');
  await guest.getByRole('button', { name: 'Clear filters' }).click();
  assert.equal(await guest.locator('.campus-card:visible').count(), 2);
  await guest.goto('/');
  await guest.locator('.home-event').first().waitFor();
  assert.equal(await guest.locator('.home-event').count(), 2);
  await fits(guest);
  assert.deepEqual(errors, []);
});

test('Admin shares a hackathon, participant grows a team and submits a file', { timeout: 90000 }, async t => {
  const baseURL = await startApp(t);
  const browser = await (process.env.UI_BROWSER === 'webkit' ? webkit : chromium).launch();
  t.after(() => browser.close());
  const admin = await browser.newPage({ baseURL, viewport: { width: 1370, height: 900 } });
  const leader = await browser.newPage({ baseURL, viewport: { width: 390, height: 844 } });
  const errors = [];
  for (const page of [admin, leader]) {
    page.setDefaultTimeout(7000);
    page.on('pageerror', e => errors.push(e.message));
  }
  const submit = async (page, selector) => {
    const navigated = page.waitForEvent('domcontentloaded');
    await page.locator(selector).click();
    await navigated;
  };
  const fits = async page => assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), page.url());
  const screenshot = async (page, name) => {
    if (process.env.INVICTUS_SCREENSHOTS) await page.screenshot({ path: '../target/' + name + '.png', animations: 'disabled' });
  };
  await admin.goto('/login');
  await admin.fill('[name=email]', email);
  await admin.fill('[name=password]', password);
  await submit(admin, '.auth-submit');
  await screenshot(admin, 'studio-admin');
  await admin.getByText('Create hackathon', { exact: true }).click();
  const day = new Date(Date.now() + 7 * 86400000).toISOString().slice(0, 10);
  await admin.fill('[name=title]', 'Build India');
  await admin.fill('[name=venue]', 'Main auditorium');
  await admin.fill('[name=description]', 'Solve a problem for your city.');
  await admin.fill('[name=startsAt]', day + 'T10:00');
  await submit(admin, '.campus-form-panel form > button');
  assert.equal(await admin.inputValue('[name=participationMode]'), 'TEAM');
  assert.equal(await admin.inputValue('[name=maxTeamSize]'), '6');
  await admin.fill('[name=capacity]', '10');
  await admin.check('[name=requireWoman]');
  await admin.check('[name=submissions]');
  await admin.fill('[name=submitBy]', day + 'T18:00');
  await admin.uncheck('[name=formats][value=ppt]');
  await fits(admin);
  await screenshot(admin, 'studio-rules');
  await submit(admin, 'form[action$="/activities"] > button');
  await submit(admin, 'form[action$="/publish"] button');
  const link = await admin.getAttribute('#public-event-link', 'href');
  assert.equal(link, '/build-india');
  await leader.goto(link);
  await leader.getByText('create a participant account', { exact: true }).click();
  await leader.fill('[name=name]', 'Six Leader');
  await leader.fill('[name=email]', 'leader@university.edu');
  await leader.fill('[name=password]', password);
  await submit(leader, '.auth-submit');
  await leader.fill('[name=teamName]', 'Six');
  await leader.selectOption('[name=leaderGender]', 'Man');
  await leader.click('[data-add-member]');
  await leader.click('[data-remove-member]');
  for (let i = 0; i < 5; i++) {
    if (i) await leader.click('[data-add-member]');
    const member = leader.locator('.member-slot').nth(i);
    await member.locator('[name=memberName]').fill('Member ' + i);
    await member.locator('[name=memberEmail]').fill('member' + i + '@university.edu');
    await member.locator('[name=memberGender]').selectOption('Man');
  }
  assert.ok(await leader.isDisabled('[data-add-member]'));
  assert.equal(await leader.locator('[name=leaderGender]').evaluate(el => el.validity.valid), false);
  await leader.locator('[name=memberGender]').last().selectOption('Woman');
  await fits(leader);
  await screenshot(leader, 'studio-mobile');
  await submit(leader, 'form[action$="/join"] button[type=submit]');
  await leader.locator('[name=submission]').setInputFiles({
    name: 'proposal.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4\\n%%EOF')
  });
  await submit(leader, 'form[action$="/submit"] button');
  await leader.getByText('proposal.pdf', { exact: true }).waitFor();
  await leader.getByText('Edit my registration', { exact: true }).click();
  assert.equal(await leader.locator('[name=memberEmail]').last().inputValue(), 'member4@university.edu');
  await fits(leader);
  await admin.locator('a[href$="/roster"]').first().click();
  await admin.getByText('proposal.pdf', { exact: true }).waitFor();
  await admin.goto('/admin');
  await admin.getByText('Delete judged hackathon', { exact: true }).click();
  await admin.fill('[action^="/admin/judged/"] [name=confirmation]', 'Campus Hackathon');
  await submit(admin, '[action^="/admin/judged/"][action$="/delete"] button');
  await admin.fill('[action="/admin/judged"] [name=title]', 'Next Edition');
  await admin.fill('[name=deadline]', day + 'T18:00');
  await submit(admin, '[action="/admin/judged"] > button');
  await admin.getByRole('heading', {
    name: 'Hackathon settings & rules',
    exact: true,
  }).waitFor();
  await leader.goto('/build-india');
  await leader.getByText('proposal.pdf', { exact: true }).waitFor();
  assert.deepEqual(errors, []);
});

test('Workspace navigation, dashboard metrics, countdown and password visibility', { timeout: 90000 }, async t => {
  const baseURL = await startApp(t);
  const browser = await (process.env.UI_BROWSER === 'webkit' ? webkit : chromium).launch();
  t.after(() => browser.close());
  const page = await browser.newPage({ baseURL, viewport: { width: 1280, height: 840 }, reducedMotion: 'reduce' });
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  page.on('console', e => { if (/Content Security Policy/.test(e.text())) errors.push(e.text()); });
  page.setDefaultTimeout(7000);
  // Hold the JS bundle to verify that loading is visible even on a cold visit.
  for (const [width, path, layout] of [[360, '/events', 'cards'], [1280, '/', 'feature']]) {
    await page.setViewportSize({ width, height: 840 });
    let release;
    const shell = new Promise(resolve => { release = resolve; });
    await page.route('**/invictus-ui/controls.js', async route => {
      await shell;
      await route.continue();
    }, { times: 1 });
    await page.goto(path, { waitUntil: 'commit' });
    const headerBounds = () => page.locator('.workspace > header').evaluate(el => {
      const { left, height } = el.getBoundingClientRect();
      return { left, height };
    });
    let initialBounds;
    try {
      initialBounds = await headerBounds();
      await page.locator('[data-page-skeleton][data-layout=' + layout + '] .skeleton-bar:visible').first().waitFor();
      assert.equal(await page.locator('[data-loading-content]').getAttribute('aria-busy'), 'true');
    } finally { release(); }
    await page.locator('[data-page-skeleton]').waitFor({ state: 'hidden' });
    await page.locator('.find-trigger').waitFor();
    assert.deepEqual(await headerBounds(), initialBounds, 'Workspace must stay in place when React mounts');
  }
  await page.getByRole('heading', { name: 'Overview' }).waitFor();
  assert.deepEqual(await page.locator('.metric small').allTextContents(),
    ['Participants', 'Teams formed', 'Checked in', 'Projects submitted']);
  assert.equal(await page.locator('.navscroll a[href="/admin"]').count(), 0);
  const kpiTargets = { participants: '/teams', teams: '/teams', checked: '/schedule', projects: '/projects' };
  for (const [key, href] of Object.entries(kpiTargets)) {
    assert.equal(await page.locator('[data-metric=' + key + '] a').getAttribute('href'), href);
  }
  await page.locator('.cb-heat').waitFor();
  assert.equal(await page.locator('.cb-heat button').count(), 42);
  const palettes = page.getByRole('button', {name:'Colour palette'});
  assert.equal(await page.locator('.workspace > header .theme-switch').count(), 0);
  assert.equal(await page.locator('.dock-theme:visible').count(), 1);
  for (const choice of ['pastel','ocean','sage','mono']) {
    await palettes.click();
    await page.getByRole('menuitemradio', {name:choice}).click();
    await page.locator('html[data-palette=' + choice + ']').waitFor();
  }
  await palettes.press('ArrowDown');
  await page.keyboard.press('ArrowDown');
  await page.locator('html[data-palette=pastel]').waitFor();
  await page.keyboard.press('Escape');
  await page.locator('html[data-palette=mono]').waitFor();
  assert.equal(await palettes.getAttribute('aria-expanded'), 'false');
  await page.locator('#sidebar .dock-theme').press('ArrowUp');
  await page.locator('#dock-appearance:popover-open').waitFor();
  await page.keyboard.press('Escape');
  await page.locator('#dock-appearance').waitFor({ state: 'hidden' });
  await page.locator('#sidebar .dock-theme').click();
  await page.locator('html[data-theme=dark]').waitFor();
  await page.getByRole('button', { name: 'Collapse sidebar' }).click();
  await page.locator('html[data-rail=compact]').waitFor();
  assert.equal(await page.locator('.dock-theme:visible').count(), 1);
  await page.getByRole('button', { name: 'Expand sidebar' }).click();
  const bars = page.locator('.cb-bars button');
  assert.equal(await bars.count(), 14);
  await bars.last().press('ArrowLeft');
  assert.equal(await bars.nth(12).getAttribute('aria-pressed'), 'true');
  const download = page.waitForEvent('download');
  await page.getByRole('button', {name:'Export CSV'}).click();
  assert.match((await download).suggestedFilename(), /^invictus-activity-.*\.csv$/);
  await page.keyboard.press('Control+k');
  const search = page.getByRole('combobox', { name: 'Search pages' });
  await search.fill('admin');
  await page.getByText(/No matching pages/).waitFor();
  await search.fill('hackathon');
  await search.press('Enter');
  await page.waitForURL('**/hackathon');
  await page.locator('.iv-hack-media .glass-reveal').waitFor();
  await page.locator('#countdown .countdown-cell').first().waitFor();
  assert.equal(await page.locator('#countdown .countdown-cell').count(), 4);
  await page.setViewportSize({ width: 360, height: 780 });
  await page.locator('.iv-hack-media .glass-reveal').waitFor();
  await page.locator('.phone-dock .dock-theme').click();
  const chosen = await page.locator('html').getAttribute('data-theme');
  assert.equal(await page.locator('.theme-switch input:checked').getAttribute('value'), chosen);
  await page.locator('.menu').click();
  await page.locator('.navscroll a[href="/events"]').waitFor();
  await page.keyboard.press('Escape');
  await page.locator('#sidebar').waitFor({ state: 'hidden' });
  for (const path of ['/', '/events', '/teams', '/projects', '/leaderboard', '/schedule',
    '/announcements', '/certificates', '/login']) {
    const response = await page.goto(path);
    assert.equal(response.status(), 200, path);
    await page.locator(path === '/login' ? '.password-toggle' : '.find-trigger').waitFor();
    if (['/', '/events'].includes(path)) await page.locator('.glass-reveal').first().waitFor();
    if (path !== '/login') await page.locator('.phone-dock').waitFor();
    assert.equal(await page.locator('html').getAttribute('data-theme'), chosen);
    assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), path);
  }
  await page.locator('.agent-stage canvas').waitFor();
  assert.equal(await page.locator('.auth-art .glass-reveal').count(), 0);
  assert.equal(await page.locator('.auth-art button:visible').count(), 0);
  await page.setViewportSize({ width: 1366, height: 800 });
  const poses = page.getByRole('button', { name: 'Poses', exact: true });
  await poses.waitFor();
  assert.equal(await page.locator('.auth-art button:visible').count(), 1);
  await poses.click();
  const states = page.locator('.auth-art figcaption button[aria-pressed]:visible');
  assert.equal(await states.count(), 12);
  await page.keyboard.press('Escape');
  assert.equal(await poses.getAttribute('aria-expanded'), 'false');
  for (let i = 0; i < 12; i++) {
    await poses.click();
    const option = states.nth(i);
    const label = await option.textContent();
    await option.click();
    assert.equal(await poses.getAttribute('aria-expanded'), 'false');
    assert.equal(await page.locator('[data-pose]').getAttribute('data-pose'), label.toLowerCase());
  }
  await poses.click();
  await page.locator('[name=email]').focus();
  assert.equal(await poses.getAttribute('aria-expanded'), 'false');
  await page.setViewportSize({ width: 360, height: 400 });
  await page.locator('[name=email]').focus();
  await page.locator('[data-pose=reading]').waitFor({ state: 'attached' });
  await page.locator('#auth-password').focus();
  await page.locator('[data-pose=asleep]').waitFor({ state: 'attached' });
  assert.ok(await page.locator('.agent-stage canvas').evaluate(el => el.getBoundingClientRect().bottom > 0));
  assert.equal(await page.locator('.auth-art button:visible').count(), 0);
  await page.getByRole('button', { name: 'Show password' }).click();
  assert.equal(await page.locator('#auth-password').getAttribute('type'), 'text');
  await page.getByRole('button', { name: 'Hide password' }).click();
  assert.equal(await page.locator('#auth-password').getAttribute('type'), 'password');
  assert.deepEqual(errors, []);
});

test('Confirm dialog, section index, live leaderboard view and dark theme', { timeout: 90000 }, async t => {
  const baseURL = await startApp(t);
  const browser = await (process.env.UI_BROWSER === 'webkit' ? webkit : chromium).launch();
  t.after(() => browser.close());
  const errors = [];
  const page = await browser.newPage({ baseURL, viewport: { width: 1280, height: 860 }, colorScheme: 'dark' });
  page.setDefaultTimeout(7000);
  page.on('pageerror', e => errors.push(e.message));
  page.on('console', e => { if (/Content Security Policy/.test(e.text())) errors.push(e.text()); });

  await page.goto('/login');
  assert.equal(await page.locator('html').getAttribute('data-theme'), 'dark');
  await page.fill('[name=email]', email);
  await page.fill('[name=password]', password);
  await Promise.all([page.waitForEvent('domcontentloaded'), page.click('.auth-submit')]);
  await page.locator('.section-index a').first().waitFor();
  assert.ok(await page.locator('.section-index a').count() >= 3);

  // Confirm dialog blocks empty confirmation and closes cleanly on Escape with focus return.
  const trigger = page.getByRole('button', { name: 'Delete judged hackathon' });
  await trigger.click();
  const dialog = page.locator('dialog.iv-dialog[open]');
  await dialog.waitFor();
  const submitBtn = dialog.locator('button[type=submit]');
  assert.equal(await submitBtn.isDisabled(), true);
  await dialog.locator('input[name=confirmation]').fill('Wrong Name');
  assert.equal(await submitBtn.isDisabled(), true);
  await dialog.locator('input[name=confirmation]').fill('Campus Hackathon');
  assert.equal(await submitBtn.isDisabled(), false);
  await page.keyboard.press('Escape');
  await dialog.waitFor({ state: 'hidden' });

  // Exercise actual role-specific navigation with fresh staff sessions.
  for (const [role, heading, path] of [
    ['Organiser', 'Organiser desk', '/organiser'], ['Judge', 'Judge queue', '/judge'],
  ]) {
    const staffEmail = role.toLowerCase() + '@example.org';
    const form = page.locator('form[action="/admin/staff"]');
    await form.locator('.invictus-selector button').first().waitFor();
    if (role === 'Judge') {
      await form.locator('.invictus-selector button').first().click();
      await page.getByText('Judge', { exact: true }).filter({ visible: true }).first().click();
    }
    await form.locator('[name=name]').fill('Sample ' + role);
    await form.locator('[name=email]').fill(staffEmail);
    await form.locator('[name=password]').fill(password);
    await Promise.all([page.waitForEvent('domcontentloaded'), form.getByText('Create staff account').click()]);
    const staff = await browser.newPage({ baseURL, viewport: { width: 1100, height: 780 }, reducedMotion: 'reduce' });
    staff.on('pageerror', e => errors.push(e.message));
    staff.setDefaultTimeout(7000);
    await staff.goto('/login');
    await staff.fill('[name=email]', staffEmail);
    await staff.fill('[name=password]', password);
    await staff.click('.auth-submit');
    await staff.getByRole('heading', { name: heading, exact: true }).waitFor();
    await staff.locator('.navscroll a[href="/"]').click();
    await staff.locator('.cb-activity').waitFor();
    await staff.locator('.navscroll a[href="' + path + '"]').click();
    await staff.getByRole('heading', { name: heading, exact: true }).waitFor();
    await staff.setViewportSize({ width: 375, height: 780 });
    assert.ok(await staff.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
    await staff.close();
  }

  // Live React leaderboard renders without static /live.js and handles empty state cleanly.
  await page.goto('/leaderboard');
  assert.equal(await page.locator('script[src="/live.js"]').count(), 0);
  await page.getByText('Provisional').waitFor();
  await page.getByText('No submissions yet').waitFor();
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  await page.setViewportSize({ width: 360, height: 780 });
  assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));

  // Missing page renders clean recovery actions.
  const res = await page.goto('/definitely-missing-route');
  assert.equal(res.status(), 404);
  await page.getByRole('link', { name: 'Return to my workspace' }).waitFor();
  await page.getByRole('link', { name: 'Campus events' }).first().waitFor();
  assert.deepEqual(errors, []);
});
