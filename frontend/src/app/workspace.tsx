import { MetricsGrid } from '@/components/primitives';
import { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { Check, Copy, Eye, EyeOff, Search, X } from 'lucide-react';
import { MenuTriggerIcon, Navigation, PageFinder, PhoneDock, setupDrawer } from './navigation';
import { Countdown, DashboardView } from './dashboard';
import { HackathonOverview } from './screens/hackathon';
import { LeaderboardView } from './screens/leaderboard';
import { enhanceAdminAccounts, enhanceDeleteZones } from './screens/admin';
import { Campus } from './campus';
import { GlassReveal } from '@/components/ui/glass-reveal';
import { copyText, readPayload } from './data';
import type { HackathonData, HomeData, LeaderboardData, ShellData } from './types';
import './workspace.css';
import './invictus.css';
import './corbel.css';
import { PalettePicker, DashboardTabs } from '@/components/ui/corbel-dashboard';
import type { Board } from './explore/model';

function PasswordToggle({ field }: { field: HTMLInputElement }) {
  const [visible, setVisible] = useState(false);
  return (
    <button
      type="button"
      className="password-toggle"
      aria-controls={field.id}
      aria-label={visible ? 'Hide password' : 'Show password'}
      onClick={() => {
        field.type = visible ? 'password' : 'text';
        setVisible(!visible);
      }}
    >
      {visible ? <EyeOff size={18} aria-hidden /> : <Eye size={18} aria-hidden />}
    </button>
  );
}

function Share({ label, href }: { label: string; href: string }) {
  const [state, setState] = useState<'ready' | 'copied' | 'manual'>('ready');
  useEffect(() => {
    if (state !== 'copied') return;
    const t = window.setTimeout(() => setState('ready'), 2600);
    return () => window.clearTimeout(t);
  }, [state]);

  return (
    <>
      <button
        type="button"
        className="secondary btn-sm"
        onClick={async () => {
          const ok = await copyText(href);
          setState(ok ? 'copied' : 'manual');
        }}
      >
        {state === 'copied' ? <Check size={15} aria-hidden /> : <Copy size={15} aria-hidden />}
        <span>{state === 'copied' ? 'Copied' : label}</span>
      </button>
      <span role="status">{state === 'copied' ? 'Event link copied.' : ''}</span>
      {state === 'manual' && (
        <input
          aria-label="Copy event address"
          readOnly
          value={href}
          autoFocus
          onFocus={e => e.target.select()}
        />
      )}
    </>
  );
}

function ScorePreview({ form }: { form: HTMLFormElement }) {
  const [score, setScore] = useState<number>();
  useEffect(() => {
    const weights = [
      form.dataset.weightImpact,
      form.dataset.weightExecution,
      form.dataset.weightOriginality,
    ];
    const fields = ['impact', 'execution', 'originality'].map(
      name => form.elements.namedItem(name) as HTMLInputElement,
    );
    const refresh = () =>
      setScore(
        fields.every(field => field && field.value !== '' && field.validity.valid)
          ? fields.reduce((sum, field, i) => sum + Number(weights[i]) * field.valueAsNumber, 0) / 10
          : undefined,
      );
    refresh();
    form.addEventListener('input', refresh);
    return () => form.removeEventListener('input', refresh);
  }, [form]);

  return (
    <>
      <output id="weighted" aria-live="polite">
        {score != null ? `Weighted score · ${Number(score.toFixed(1))} / 100` : ''}
      </output>
      <progress id="score-progress" className="meter" aria-label="Weighted score" max={100} value={score ?? 0} />
    </>
  );
}

function TableSearch({ rows }: { rows: HTMLTableRowElement[] }) {
  const [text, setText] = useState('');
  const apply = (next: string) => {
    setText(next);
    const q = next.trim().toLowerCase();
    for (const row of rows) {
      row.hidden = Boolean(q) && !(row.textContent ?? '').toLowerCase().includes(q);
    }
  };
  const visible = rows.filter(r => !r.hidden).length;
  return (
    <div className="table-search">
      <label>
        <Search size={16} aria-hidden />
        <input
          type="search"
          aria-label="Filter table"
          placeholder="Filter table…"
          value={text}
          onChange={e => apply(e.target.value)}
        />
        {text && (
          <button
            type="button"
            className="iv-search-clear"
            aria-label="Clear filter"
            onClick={() => apply('')}
          >
            <X size={14} aria-hidden />
          </button>
        )}
      </label>
      <small role="status">
        {visible} of {rows.length} rows
      </small>
    </div>
  );
}

function SectionIndex({ headings }: { headings: HTMLElement[] }) {
  const [activeId, setActiveId] = useState(headings[0]?.id ?? '');
  useEffect(() => {
    if (!('IntersectionObserver' in window)) return;
    const observer = new IntersectionObserver(
      entries => {
        const visible = entries.find(e => e.isIntersecting);
        if (visible?.target.id) setActiveId(visible.target.id);
      },
      { rootMargin: '-90px 0px -65% 0px', threshold: 0 },
    );
    headings.forEach(h => observer.observe(h));
    return () => observer.disconnect();
  }, [headings]);

  return (
    <nav className="section-index" aria-label="On this page">
      {headings.map((h, i) => (
        <a
          key={h.id}
          href={'#' + h.id}
          className={activeId === h.id ? 'is-active' : undefined}
          aria-current={activeId === h.id ? 'location' : undefined}
          onClick={() => setActiveId(h.id)}
        >
          <span>{i + 1}</span>
          {h.textContent}
        </a>
      ))}
    </nav>
  );
}

/**
 * Replaces static/workspace.js bfcache guard so logged-out Back navigation never
 * displays a cached private staff or admin roster.
 */
function protectRosterHistory() {
  const roster = document.querySelector<HTMLElement>('[data-private-roster]');
  if (!roster) return;
  window.addEventListener('pagehide', event => {
    if (event.persisted) roster.hidden = true;
  });
  window.addEventListener('pageshow', event => {
    if (event.persisted) location.reload();
  });
}

function enhanceEventPaths() {
  const nodes = document.querySelectorAll<HTMLElement>('[data-event-path]');
  for (const node of nodes) {
    const raw = node.textContent ?? '';
    if (!raw.startsWith('http') && raw.startsWith('/')) {
      node.textContent = location.origin + raw;
    }
  }
}

export function startWorkspace() {
  const page = document.body.dataset.page;
  document.documentElement.dataset.reactShell = 'true';

  protectRosterHistory();
  setupDrawer();
  enhanceEventPaths();

  const menuBtn = document.querySelector<HTMLElement>('.menu');
  if (menuBtn && !menuBtn.querySelector('.lucide')) {
    createRoot(menuBtn).render(<MenuTriggerIcon />);
  }

  if (['admin', 'campus-activity-form', 'event', 'organiser'].includes(page ?? '')) {
    const headings = Array.from(
      document.querySelectorAll<HTMLElement>('main .panel-head h2, main .studio-step h2'),
    );
    const pageHeading = document.querySelector<HTMLElement>('.pageheading, .iv-page-header');
    if (headings.length >= 3 && pageHeading) {
      headings.forEach((h, i) => {
        if (!h.id) h.id = 'section-' + (i + 1);
        h.tabIndex = -1;
      });
      const index = document.createElement('div');
      pageHeading.after(index);
      createRoot(index).render(<SectionIndex headings={headings} />);
    }
  }

  const shell = readPayload<ShellData>('#shell-payload');
  const explore = document.querySelector<HTMLElement>('[data-explore]');
  const board = readPayload<Board>('#explore-payload');
  if (explore && board && shell) {
    void import('./explore/Explore').then(({ Explore }) => {
      createRoot(explore).render(<Explore data={board} shell={shell}/>);
    });
  }
  const nav = document.querySelector<HTMLElement>('.navscroll');
  const finder = document.querySelector<HTMLElement>('[data-finder]');
  const links = shell?.nav ?? [];
  const palette = document.querySelector<HTMLElement>('.palette-host');
  if (palette) createRoot(palette).render(<PalettePicker />);
  const top = document.querySelector<HTMLElement>('.corbel-top');
  if (top && links.length) {
    createRoot(top).render(<DashboardTabs links={links} />);
    const dock = document.createElement('div');
    document.body.append(dock);
    createRoot(dock).render(<PhoneDock links={links} />);
  }

  if (nav && links.length) {
    createRoot(nav).render(<Navigation links={links} />);
  }
  if (finder && links.length) {
    createRoot(finder).render(<PageFinder links={links} />);
  }

  const homeHost = document.querySelector<HTMLElement>('[data-dashboard]');
  const homeData = readPayload<HomeData>('#home-payload');
  if (homeHost && homeData) {
    createRoot(homeHost).render(<DashboardView data={homeData} links={links} />);
  }

  const stats = document.querySelector<HTMLElement>('[data-event-metrics]');
  const totals = readPayload<HackathonData['metrics']>('#metrics-payload');
  if (stats && totals?.length) createRoot(stats).render(<MetricsGrid items={totals} />);

  const hackHost = document.querySelector<HTMLElement>('[data-hackathon-screen]');
  const hackData = readPayload<HackathonData>('#hackathon-payload');
  if (hackHost && hackData) {
    createRoot(hackHost).render(<HackathonOverview data={hackData} />);
  }

  const lbHost = document.querySelector<HTMLElement>('[data-leaderboard-screen]');
  const lbData = readPayload<LeaderboardData>('#leaderboard-payload');
  if (lbHost && lbData) {
    createRoot(lbHost).render(<LeaderboardView initial={lbData} />);
  }

  const cover = document.querySelector<HTMLElement>('.auth-art');
  if (cover) {
    void import('@/components/ui/auth-cover').then(({ AuthCover }) => {
      createRoot(cover).render(<AuthCover />);
    });
  }

  const password = document.querySelector<HTMLInputElement>('#auth-password');
  const toggle = document.querySelector<HTMLElement>('[data-password-toggle]');
  if (password && toggle) createRoot(toggle).render(<PasswordToggle field={password} />);

  const countdown = document.querySelector<HTMLElement>('#countdown');
  if (countdown && !hackHost) {
    createRoot(countdown).render(<Countdown deadline={Number(countdown.dataset.deadline)} />);
  }

  const art = document.querySelector<HTMLElement>('[data-campus-art]');
  if (art && !hackHost) createRoot(art).render(<Campus />);

  const headingMark = document.querySelector<HTMLElement>('[data-heading-mark]');
  if (headingMark) createRoot(headingMark).render(<GlassReveal />);

  const meter = document.querySelector<HTMLElement>('.scorecard .score-meter');
  if (meter) {
    const form = meter.closest('form');
    if (form) createRoot(meter).render(<ScorePreview form={form} />);
  }

  const shareHosts = document.querySelectorAll<HTMLElement>('[data-share-event]');
  const eventLink = document.querySelector<HTMLAnchorElement>('#public-event-link');
  for (const share of shareHosts) {
    createRoot(share).render(
      <Share
        label={share.getAttribute('data-share-event') ?? 'Copy link'}
        href={eventLink?.href ?? location.origin + location.pathname}
      />,
    );
  }

  enhanceDeleteZones();
  enhanceAdminAccounts();

  for (const table of document.querySelectorAll<HTMLTableElement>('.tablewrap > table')) {
    if (table.closest('#standings') || table.querySelector('[type=checkbox]')) continue;
    const rows = Array.from(table.tBodies[0]?.rows ?? []);
    if (rows.length < 5) continue;
    const search = document.createElement('div');
    table.parentElement?.before(search);
    createRoot(search).render(<TableSearch rows={rows} />);
  }
}
