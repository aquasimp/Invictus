import type { ShellData } from '../types';

// A standalone Sites tour can supply a tab-local transport before Explore mounts.
// The Java workspace always uses the authenticated, same-origin API.
export const tour = (document.querySelector('[data-explore]') as
  | (HTMLElement & { tour?: { request: typeof fetch; start: (path?: string) => void } })
  | null)?.tour;
export const exploreRequest = tour?.request ?? fetch;

export interface Listing {
  id: number;
  kind: string;
  title: string;
  company: string;
  mode: string;
  location: string;
  reward: string;
  skills: string;
  description: string;
  eligibility: string;
  closesAt: number;
  startsAt: number | null;
  duration: number | null;
  seats: number | null;
  assessment: string;
  blind: boolean;
  createdAt: number;
  closed: boolean;
  booked: number;
  fee: number;
  codingTask: string;
  managed: boolean;
}
export interface Application {
  id: number;
  listing: number;
  name: string;
  email: string;
  pitch: string;
  link: string;
  skills: string;
  proofs: string;
  stage: string;
  note: string;
  sentAt: number;
  updatedAt: number;
  meeting: string;
}
export interface Profile {
  id: number;
  name: string;
  headline: string | null;
  skills: string;
  seeking: string | null;
  about: string | null;
  portfolio: string | null;
  discoverable: boolean;
  badges: string[];
}
export interface Lesson {
  key: string;
  title: string;
  skill: string;
  text: string;
  questions: { prompt: string; options: string[] }[];
}
export type Result = { score: number; review: { correct: number; explanation: string }[] };
export type Brief = { key: string; title: string; skills: string; description: string; deliverable: string };
export type Entry = {
  id: number;
  author: number;
  name: string;
  brief: string;
  title: string;
  summary: string;
  link: string;
  shared: boolean;
  votes: number;
  voted: boolean;
};
export type Connection = {
  id: number;
  other: number;
  name: string;
  incoming: boolean;
  state: string;
  intro: string;
};
export type Appointment = { title: string; start: number; end: number | null; href: string };
export type Session = {
  id: number;
  application: number | null;
  topic: string;
  started: number;
  shared: boolean;
  turns: { number: number; question: string; answer: string | null; feedback: string | null }[];
};
export type Receipt = {
  reference: string;
  listing: number;
  paise: number;
  provider: string;
  state: string;
  expires: number;
  updated: number;
};
export interface Board {
  checkoutMode: string;
  coach: string;
  tasks: { key: string; title: string; prompt: string; examples: { input: number[]; expected: number }[] }[];
  solutions?: { key: string; source: string; solved: boolean }[];
  interviews?: Session[];
  receipts?: Receipt[];
  reports?: {
    application: number;
    consent: number;
    interruptions: number;
    pastes: number;
    gaps: number;
    note: string;
    reviewed: number | null;
  }[];
  integrations?: {
    ats: boolean;
    slack: boolean;
    feed: boolean;
    events: {
      id: number;
      occurredAt: number;
      listing: number;
      application: number | null;
      kind: string;
      stage: string;
    }[];
    deliveries: {
      id: number;
      channel: string;
      state: string;
      attempts: number;
      status: number | null;
      retryAt: number;
    }[];
  };
  alerts?: string[];
  exam?: {
    minutes: number;
    passMark: number;
    count: number;
    monitored: boolean;
    expires: number | null;
    score: number | null;
    serverTime: number;
    questions: Lesson['questions'];
  };
  tab: string;
  key: string | null;
  now: number;
  kinds: string[];
  listings: Listing[];
  briefs: Brief[];
  lessons: Lesson[];
  events: {
    key: string;
    title: string;
    kind: string;
    venue: string;
    description: string;
    skills: string;
    href: string;
    date: number;
    closed: boolean;
    banner: string;
  }[];
  entries?: Entry[];
  profile?: Profile;
  people?: Profile[];
  agenda?: Appointment[];
  applications?: Application[];
  pipeline?: Application[];
  saved?: string[];
  scores?: { track: string; best: number; attempts: number; lastAt: number }[];
  notices?: { id: number; body: string; destination: string; createdAt: number; seen: boolean }[];
  connections?: Connection[];
  messages?: { id: number; connection: number; mine: boolean; body: string; sentAt: number }[];
}
export type Item = {
  key: string;
  kind: string;
  title: string;
  company: string;
  skills: string;
  description: string;
  mode: string;
  meta: string;
  when?: number;
  closed?: boolean;
  href?: string;
  image?: string;
  listing?: Listing;
  lesson?: Lesson;
  brief?: Brief;
};
export type Params = Record<
  string,
  | string
  | number
  | boolean
  | null
  | {
      monitored?: boolean;
      minutes: number;
      passMark: number;
      questions: { prompt: string; options: string[]; correct: number }[];
    }
>;
export type Context = {
  data: Board;
  shell: ShellData;
  items: Item[];
  saved: string[];
  busy: boolean;
  post: <T = void>(path: string, fields: Params, json?: boolean) => Promise<T>;
  act: (path: string, fields: Params, destination?: string, json?: boolean) => void;
  toggle: (key: string) => void;
};
export const itemUrl = (key: string) => '/explore/item/' + key;
export const personUrl = (id: number) => '/explore/person/' + id;
export const studioUrl = (id: number) => '/explore/studio/' + id;
export const login = (register = false) =>
  (register ? '/register' : '/login') + '?next=' + encodeURIComponent(location.pathname);
export function catalogue(d: Board): Item[] {
  return [
    ...d.listings.map((l) => ({
      key: 'job-' + l.id,
      kind: l.kind,
      title: l.title,
      company: l.company,
      skills: l.skills,
      description: l.description,
      mode: l.mode,
      meta: l.startsAt
        ? (l.fee ? '₹' + l.fee + ' · ' : '') +
          (l.seats! - l.booked) +
          (l.seats! - l.booked === 1 ? ' seat left' : ' seats left')
        : l.reward || l.location || l.eligibility,
      when: l.closesAt,
      closed: l.closed || l.closesAt <= d.now,
      listing: l,
    })),
    ...d.events.map((e) => ({
      key: e.key,
      kind: e.key.startsWith('hack-') ? 'Hackathon' : 'Campus',
      title: e.title,
      company: e.key.startsWith('hack-') ? 'Invictus' : e.kind,
      skills: e.skills,
      description: e.description,
      mode: e.venue || 'Campus',
      meta: e.key.startsWith('hack-') ? 'Team challenge' : 'Campus event',
      when: e.date,
      closed: e.closed,
      href: e.href,
      image: e.banner ? '/files/' + e.banner + '?inline=1' : undefined,
    })),
    ...d.briefs.map((b) => ({
      key: 'brief-' + b.key,
      kind: 'Challenge',
      title: b.title,
      company: 'Invictus Studio',
      skills: b.skills,
      description: b.description,
      mode: 'Self-paced',
      meta: 'Portfolio project',
      brief: b,
    })),
    ...d.lessons.map((l) => ({
      key: 'lab-' + l.key,
      kind: 'Practice',
      title: l.title,
      company: 'Invictus Learn',
      skills: l.skill,
      description: l.text,
      mode: 'Self-paced',
      meta: l.questions.length + ' questions',
      lesson: l,
    })),
  ];
}
export function stamp(ms: number, short = false) {
  return new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Asia/Kolkata',
    day: 'numeric',
    month: 'short',
    ...(!short && { year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: true }),
  }).format(ms);
}
export const tags = (text?: string | null) =>
  Array.from(
    new Set(
      (text || '')
        .split(/[,;\n]/)
        .map((t) => t.trim())
        .filter(Boolean),
    ),
  );
export const badge = (d: Board, key: string) => d.lessons.find((l) => l.key === key)?.skill || key;
export function skills(d: Board, p = d.profile) {
  return [...tags(p?.skills), ...(p?.badges || []).map((b) => badge(d, b))];
}
export const common = (wants: string[], has: string[]) =>
  wants.filter((t) => has.some((s) => t.toLowerCase() === s.toLowerCase()));
export function matched(d: Board, item: Item) {
  return common(tags(item.skills), skills(d));
}
export function conflicts(d: Board, l: Listing) {
  return d.agenda?.find(
    (a) =>
      a.href !== itemUrl('job-' + l.id) &&
      l.startsAt != null &&
      l.startsAt < (a.end ?? a.start + 1) &&
      l.startsAt + l.duration! * 60000 > a.start,
  );
}
export function fields(form: HTMLFormElement) {
  const values: Record<string, string> = {};
  new FormData(form).forEach((v, k) => (values[k] = String(v)));
  return values;
}
export function calendar(a: Appointment) {
  const utc = (date: number) =>
    new Date(date)
      .toISOString()
      .replace(/[-:]/g, '')
      .replace(/\.\d+Z$/, 'Z');
  const title = a.title.replace(/([\\,;])/g, '\\$1').replace(/[\r\n]+/g, ' ');
  const text = [
    'BEGIN:VCALENDAR',
    'VERSION:2.0',
    'PRODID:-//Invictus//Explore//EN',
    'BEGIN:VEVENT',
    'UID:' + encodeURIComponent(a.href) + '@' + location.hostname,
    'DTSTAMP:' + utc(Date.now()),
    'DTSTART:' + utc(a.start),
    'DTEND:' + utc(a.end ?? a.start + 30 * 60000),
    'SUMMARY:' + title,
    'URL:' + location.origin + a.href,
    'BEGIN:VALARM',
    'TRIGGER:-PT30M',
    'ACTION:DISPLAY',
    'DESCRIPTION:Invictus reminder',
    'END:VALARM',
    'END:VEVENT',
    'END:VCALENDAR',
    '',
  ].join('\r\n');
  const dl = document.createElement('a');
  dl.href = URL.createObjectURL(new Blob([text], { type: 'text/calendar;charset=utf-8' }));
  dl.download = 'Invictus.ics';
  dl.click();
  setTimeout(() => URL.revokeObjectURL(dl.href), 1000);
}
