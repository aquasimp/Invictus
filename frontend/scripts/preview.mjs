// Local-only, disposable tour. No seed accounts or fictional listings enter the normal database.
import { spawn } from 'node:child_process';
import { randomUUID } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { once } from 'node:events';

import { previewServices } from './fixture.mjs';
const services = await previewServices();
const jar =
  process.env.INVICTUS_PREVIEW_JAR ||
  fileURLToPath(new URL('../../target/invictus-1.0.0.jar', import.meta.url));
const email = 'host@example.test';
const password = randomUUID();
const app = spawn(
  'java',
  [
    '-jar',
    jar,
    '--server.address=127.0.0.1',
    ...services.args,
    '--server.servlet.session.cookie.secure=false',
    '--spring.datasource.url=jdbc:h2:mem:invictusPreview;DB_CLOSE_DELAY=-1',
    '--invictus.google.client-id=',
    '--invictus.github.client-id=',
    '--invictus.twitter.client-id=',
  ],
  {
    windowsHide: true,
    env: { ...process.env, INVICTUS_ADMIN_EMAIL: email, INVICTUS_ADMIN_PASSWORD: password },
  },
);
app.stderr.pipe(process.stderr);
process.on('exit', () => app.kill());
process.on('SIGINT', () => app.kill());
process.on('SIGTERM', () => app.kill());
const base = await new Promise((resolve, reject) => {
  let log = '';
  app.once('error', reject);
  app.once('exit', () => reject(Error(log)));
  app.stdout.on('data', (buf) => {
    log += buf;
    const port = log.match(/Tomcat started on port (\d+)/)?.[1];
    if (port && log.includes('Started InvictusApplication')) resolve('http://127.0.0.1:' + port);
    if (log.length > 40000) log = log.slice(-10000);
  });
});

async function user(name) {
  let cookie = '',
    csrf = '';
  async function request(path, values, json = true) {
    const r = await fetch(base + path, {
      redirect: 'manual',
      method: values ? 'POST' : 'GET',
      headers: {
        cookie,
        'X-CSRF-Token': csrf,
        ...(values && json ? { 'Content-Type': 'application/json' } : {}),
      },
      body: values ? (json ? JSON.stringify(values) : new URLSearchParams(values)) : undefined,
    });
    for (const raw of r.headers.getSetCookie()) if (raw.startsWith('JSESSIONID=')) cookie = raw.split(';')[0];
    const body = await r.text();
    if (!r.ok && r.status !== 303) throw Error(path + ' ' + r.status + ' ' + body.slice(0, 240));
    csrf = body.match(/name="_csrf" value="([^"]+)"/)?.[1] || csrf;
    return body;
  }
  // Spring logs "Started" before the first-run database seeder has committed.
  for (let attempt = 0; ; attempt++) {
    try {
      await request('/login');
      break;
    } catch (e) {
      if (attempt >= 30 || !e.message.startsWith('/login 503')) throw e;
      await new Promise((resolve) => setTimeout(resolve, 200));
    }
  }
  if (!name) await request('/login', { email, password }, false);
  else
    await request(
      '/register',
      { name, email: name.split(' ')[0].toLowerCase() + '@example.test', password, next: '/explore' },
      false,
    );
  await request('/explore');
  return request;
}

const host = await user();
const day = 86400000;
const now = Date.now();
const listings = [
  [
    'Scholarship',
    'Community builder grant',
    'Ember Collective',
    'Product, Research',
    '₹50,000 grant',
    20,
    'Show how your student group will improve public spaces on campus. Include a budget and an eight-week plan.',
  ],
  [
    'Workshop',
    'Design for low bandwidth',
    'Forma School',
    'Design, Accessibility',
    'Hands-on workshop',
    9,
    'Bring a sign-up flow and turn it into a working offline experience in a hands-on group session.',
  ],
  [
    'Job',
    'Backend engineer',
    'Northline',
    'Java, SQL',
    '₹9–12 LPA',
    12,
    'Own the API for a neighbourhood delivery network. Tell us how you would keep a pickup slot from being booked twice.',
  ],
  [
    'Mentorship',
    'Portfolio review',
    'Mira Shah',
    'Design, Product',
    '1:1 review',
    4,
    'A private 30-minute review. Bring one case study and one decision you found difficult to make.',
  ],
  [
    'Internship',
    'Product design intern',
    'Forma Studio',
    'Design, Research',
    '₹25,000/month',
    7,
    'Work with a small research team on a mobile ticketing product. Share a case study that shows how user feedback affected your design.',
  ],
  [
    'Competition',
    'City data challenge',
    'Transit Lab',
    'SQL, Analytics',
    '₹1,00,000 prize pool',
    14,
    'Use a public transport dataset to make one practical recommendation for a bus operator. Submit a chart, a reproducible analysis and a two-minute pitch.',
  ],
];
for (const [kind, title, company, skills, reward, days, description] of listings) {
  const session = ['Workshop', 'Mentorship'].includes(kind);
  await host('/explore/publish', {
    kind,
    title,
    company: company + ' · Demo',
    skills,
    reward,
    mode: 'Remote',
    eligibility: 'Open to all participants',
    description: 'Local demo only. ' + description,
    closesAt: now + days * day,
    startsAt: session ? now + (days + 1) * day : null,
    seats: session ? (kind === 'Mentorship' ? 1 : 20) : null,
    duration: session ? 30 : null,
    meeting: session ? 'https://example.org/demo-session' : '',
    assessment: '',
    codingTask: kind === 'Job' ? 'peak' : '',
    fee: kind === 'Workshop' ? 499 : 0,
    blind: kind === 'Job',
    exam:
      kind === 'Internship'
        ? {
            minutes: 5,
            monitored: true,
            passMark: 1,
            questions: [
              {
                prompt: 'Which approach helps anyone who cannot distinguish red from green?',
                options: ['Make every border red', 'Explain each error in text', 'Reduce contrast'],
                correct: 1,
              },
              {
                prompt: 'A submission fails on a train. What helps the commuter most?',
                options: ['Keep the draft and offer retry', 'Delete the form', 'Remove labels'],
                correct: 0,
              },
            ],
          }
        : null,
  });
}
for (const [name, headline, skills, seeking] of [
  ['Maya Rao', 'Interaction designer', 'Design, Research', 'Java, SQL'],
  ['Ari Das', 'Backend developer', 'Java, Algorithms', 'Design, Pitching'],
  ['Kai Roy', 'Data storyteller', 'Analytics, SQL', 'Research, Product'],
]) {
  const request = await user(name);
  await request('/explore/profile', {
    headline: headline + ' · Demo',
    skills,
    seeking,
    about: 'Local demo profile.',
    portfolio: '',
    discoverable: true,
  });
  if (name === 'Maya Rao')
    await request('/explore/entry', {
      brief: 'night',
      title: 'Night routes',
      summary: 'Demo project · An offline journey card for the last bus home.',
      link: 'https://example.org/demo-route',
      shared: true,
    });
}
console.log('Local demo · Data expires when this process stops');
console.log(base + '/explore');
console.log('Host login      ' + email);
console.log('Participant     maya@example.test');
console.log('Demo password   ' + password);
if (process.send) process.send({ ready: true, base, password, token: services.token });
process.on('message', (msg) => {
  if (msg === 'stop') app.kill();
});
await once(app, 'exit');
services.close();
process.disconnect?.();
