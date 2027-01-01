import { useEffect, useRef, useState } from 'react';
import {
  ArrowRight,
  Bookmark,
  BriefcaseBusiness,
  Compass,
  GraduationCap,
  Inbox,
  Orbit,
  Search,
  SlidersHorizontal,
  UsersRound,
  UserRound,
  Layers3,
  Plus,
  X,
} from 'lucide-react';
import type { ShellData } from '../types';
import { OrbitArt } from './art';
import {
  catalogue,
  exploreRequest,
  tour,
  itemUrl,
  login,
  matched,
  tags,
  type Board,
  type Context,
  type Item,
  type Params,
} from './model';
import { Empty, Grid, Heading, Join } from './shared';
import { Detail, Learn } from './Learning';
import { Activity, Studio } from './Hiring';
import { People, Person, ProfileEditor, InboxView, Showcase } from './Network';
import { CodeLab, Interviews, Integrations } from './Platform';
import './explore.css';
import './platform.css';

function Discover({ ctx }: { ctx: Context }) {
  const { data, items } = ctx;
  const params = new URLSearchParams(location.search);
  const [query, search] = useState(params.get('q') || '');
  const [category, choose] = useState(params.get('kind') || 'All');
  const [sort, order] = useState('Recommended');
  const [mode, filter] = useState('Any mode');
  const [closed, include] = useState(false);
  const [savedOnly, limit] = useState(false);
  const [limitCount, more] = useState(12);
  const [open, expand] = useState(false);
  const categories = [
    'All',
    'Jobs',
    'Internships',
    'Competitions',
    'Mentorships',
    'Workshops',
    'Scholarships',
    'Practice',
  ];
  const group = (i: Item) =>
    ['Hackathon', 'Competition', 'Challenge'].includes(i.kind)
      ? 'Competitions'
      : i.kind === 'Practice'
        ? 'Practice'
        : i.kind === 'Campus'
          ? 'Campus'
          : i.kind + 's';
  if (items.some((i) => i.kind === 'Campus')) categories.push('Campus');
  const score = (i: Item) => matched(data, i).length / Math.max(tags(i.skills).length, 1);
  const visible = items.filter(
    (i) =>
      (closed || !i.closed) &&
      (!savedOnly || ctx.saved.includes(i.key)) &&
      (category === 'All' || group(i) === category) &&
      (mode === 'Any mode' || i.mode === mode) &&
      query
        .toLowerCase()
        .trim()
        .split(/\s+/)
        .every((q) =>
          [i.title, i.description, i.skills, i.company, i.mode, i.kind, i.listing?.location, i.meta]
            .join(' ')
            .toLowerCase()
            .includes(q),
        ),
  );
  if (sort === 'Closing soon') visible.sort((a, b) => (a.when ?? Infinity) - (b.when ?? Infinity));
  else if (sort === 'Recommended') visible.sort((a, b) => score(b) - score(a));
  function reset() {
    choose('All');
    search('');
    filter('Any mode');
    limit(false);
    include(false);
    order('Recommended');
  }
  const extras = [savedOnly, closed, mode !== 'Any mode'].filter(Boolean).length;
  return (
    <>
      <section className="xp-hero">
        <OrbitArt />
        <div>
          <span className="xp-label">
            <Orbit size={16} /> Invictus Explore
          </span>
          <h1>
            Find your next <em>move.</em>
          </h1>
          <p>From your first challenge to your next role.</p>
          <div className="xp-search">
            <Search size={20} />
            <input
              type="search"
              aria-label="Search opportunities"
              value={query}
              placeholder="Search roles, skills or organisations"
              onChange={(e) => search(e.target.value)}
            />
            <button
              type="button"
              aria-label="Go to results"
              onClick={() => document.getElementById('xp-results')?.scrollIntoView({ block: 'start' })}
            >
              <ArrowRight size={21} />
            </button>
          </div>
        </div>
      </section>
      <div className="xp-categories" aria-label="Opportunity types">
        {categories.map((c) => (
          <button key={c} aria-pressed={category === c} onClick={() => choose(c)}>
            {c}
          </button>
        ))}
      </div>
      <div id="xp-results" className="xp-row xp-between">
        <h2>
          {category === 'All' ? 'Opportunities' : category} <small aria-live="polite">{visible.length}</small>
        </h2>
        <div className="xp-row">
          <select aria-label="Order results" value={sort} onChange={(e) => order(e.target.value)}>
            <option>Recommended</option>
            <option>Closing soon</option>
            <option>Newest listings</option>
          </select>
          <button className="alt" aria-expanded={open} onClick={() => expand(!open)}>
            <SlidersHorizontal size={16} />
            Filters {extras || ''}
          </button>
        </div>
      </div>
      {open && (
        <div className="xp-box xp-row">
          <select aria-label="Mode" value={mode} onChange={(e) => filter(e.target.value)}>
            {['Any mode', 'Remote', 'Hybrid', 'On site', 'Self-paced'].map((m) => (
              <option key={m}>{m}</option>
            ))}
          </select>
          <label className="xp-check">
            <input type="checkbox" checked={closed} onChange={(e) => include(e.target.checked)} />
            Include closed
          </label>
          {ctx.shell.user && (
            <label className="xp-check">
              <input type="checkbox" checked={savedOnly} onChange={(e) => limit(e.target.checked)} />
              Saved only
            </label>
          )}
          <button className="alt" onClick={reset}>
            Clear all
          </button>
        </div>
      )}
      {visible.length ? (
        <Grid ctx={ctx} items={visible.slice(0, limitCount)} />
      ) : (
        <Empty>
          <h3>
            {items.some((i) => category === 'All' || group(i) === category)
              ? 'No matches with these filters'
              : 'No ' + category.toLowerCase() + ' posted yet'}
          </h3>
          <div className="xp-row">
            <button onClick={reset}>Show everything</button>
            {ctx.shell.canOrganise && (
              <a className="xp-btn alt" href="/explore/studio">
                Post an opportunity
              </a>
            )}
            {data.profile && (
              <a className="xp-btn alt" href="/explore/activity">
                Set up a keyword alert
              </a>
            )}
          </div>
        </Empty>
      )}
      {visible.length > limitCount && (
        <button className="alt" onClick={() => more(limitCount + 12)}>
          Show more
        </button>
      )}
    </>
  );
}

function Screen({ ctx }: { ctx: Context }) {
  const { data, shell } = ctx;
  const privatePage = ['activity', 'profile', 'inbox', 'chat', 'studio'].includes(data.tab);
  if (privatePage && !shell.user)
    return (
      <section className="xp-box">
        <Join />
      </section>
    );
  switch (data.tab) {
    case 'item': {
      const item = ctx.items.find((i) => i.key === data.key);
      return item ? (
        <Detail ctx={ctx} item={item} />
      ) : (
        <Empty>
          This opportunity is unavailable.{' '}
          <a className="xp-link" href="/explore">
            Back to Explore
          </a>
        </Empty>
      );
    }
    case 'code':
      return <CodeLab ctx={ctx} />;
    case 'interview':
      return <Interviews ctx={ctx} />;
    case 'integrations':
      return <Integrations ctx={ctx} />;
    case 'learn':
      return <Learn ctx={ctx} />;
    case 'profile':
      return data.profile ? (
        <ProfileEditor ctx={ctx} />
      ) : (
        <Empty>Career profiles are for participant accounts.</Empty>
      );
    case 'people':
      return <People ctx={ctx} />;
    case 'person':
      return <Person ctx={ctx} />;
    case 'inbox':
    case 'chat':
      return <InboxView ctx={ctx} />;
    case 'showcase':
      return <Showcase ctx={ctx} />;
    case 'activity':
      return <Activity ctx={ctx} />;
    case 'studio':
      return shell.canOrganise ? (
        <Studio ctx={ctx} />
      ) : (
        <>
          <Heading title="Host with Invictus" />
          <Empty>
            Ask your Invictus administrator for an organiser account to publish opportunities and manage
            applicants.
          </Empty>
        </>
      );
    default:
      return <Discover ctx={ctx} />;
  }
}

export function Explore({ data, shell }: { data: Board; shell: ShellData }) {
  useEffect(() => {
    document.querySelector('.xp-nav [aria-current]')?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
  }, []);
  const [saved, setSaved] = useState(data.saved || []);
  const [busy, setBusy] = useState(false);
  const lock = useRef(false);
  const [error, showError] = useState('');
  async function post<T = void>(path: string, fields: Params, json = false): Promise<T> {
    if (lock.current) throw Error('Pending request');
    lock.current = true;
    setBusy(true);
    showError('');
    try {
      const body = new URLSearchParams();
      for (const [k, v] of Object.entries(fields)) if (v != null) body.set(k, String(v));
      const res = await exploreRequest('/explore/' + path, {
        method: 'POST',
        headers: { 'X-CSRF-Token': shell.csrf, ...(json ? { 'Content-Type': 'application/json' } : {}) },
        body: json ? JSON.stringify(fields) : body,
      });
      const result = res.headers.get('content-type')?.includes('application/json') ? await res.json() : null;
      if (!res.ok)
        throw Error(
          result?.message ||
            (res.status === 403
              ? 'Sign in again or reload this page.'
              : 'Unable to save. Refresh and check your data.'),
        );
      return result;
    } catch (e) {
      showError(e instanceof Error ? e.message : 'Please try again.');
      throw e;
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  function act(path: string, fields: Params, destination?: string, json = false) {
    post<{ id?: number; checkout?: string } | null>(path, fields, json)
      .then((r) => {
        if (r?.checkout) location.assign(r.checkout);
        else if (path === 'interview/start' && r) location.assign('/explore/interview/' + r.id);
        else if (path === 'publish' && r) location.assign('/explore/studio/' + r.id);
        else if (destination) location.assign(destination);
        else location.reload();
      })
      .catch(() => {});
  }
  function toggle(key: string) {
    if (!shell.user) {
      if (tour) return tour.start(itemUrl(key));
      location.assign('/login?next=' + encodeURIComponent(itemUrl(key)));
      return;
    }
    const save = !saved.includes(key);
    post('save', { key, save })
      .then(() => setSaved(save ? [...saved, key] : saved.filter((k) => k !== key)))
      .catch(() => {});
  }
  const ctx: Context = { data, shell, items: catalogue(data), saved, busy, post, act, toggle };
  const unread = data.notices?.filter((n) => !n.seen).length || 0;
  const links = [
    { tab: 'discover', label: 'Discover', icon: Compass },
    { tab: 'learn', label: 'Learn & practice', icon: GraduationCap },
    { tab: 'people', label: 'Team up', icon: UsersRound },
    { tab: 'showcase', label: 'Showcase', icon: Layers3 },
    ...(shell.user
      ? [
          { tab: 'activity', label: 'My activity', icon: Bookmark },
          { tab: 'inbox', label: 'Inbox', icon: Inbox },
        ]
      : []),
    ...(data.profile ? [{ tab: 'profile', label: 'Profile', icon: UserRound }] : []),
    ...(shell.canOrganise ? [{ tab: 'studio', label: 'Host studio', icon: BriefcaseBusiness }] : []),
  ];
  return (
    <div className="xp">
      <nav className="xp-nav" aria-label="Explore sections">
        {links.map(({ tab, label, icon: Icon }) => (
          <a
            key={tab}
            href={tab === 'discover' ? '/explore' : '/explore/' + tab}
            aria-current={
              data.tab === tab ||
              (tab === 'learn' && ['code', 'interview'].includes(data.tab)) ||
              (tab === 'studio' && data.tab === 'integrations')
                ? 'page'
                : undefined
            }
          >
            <Icon size={16} />
            {label}
            {tab === 'inbox' && unread > 0 && <b>{unread}</b>}
          </a>
        ))}
        {!shell.user && (tour ? (
          <button type="button" className="xp-new" onClick={() => tour?.start()}>
            <Plus size={15} />
            Try demo
          </button>
        ) : (
          <a className="xp-new" href={login(true)}>
            <Plus size={15} />
            Create account
          </a>
        ))}
      </nav>
      {error && (
        <div role="alert" className="xp-error">
          {error}
          <button type="button" aria-label="Dismiss error" onClick={() => showError('')}>
            <X size={16} />
          </button>
        </div>
      )}
      <Screen ctx={ctx} />
    </div>
  );
}
