// Adapted for Invictus from Corbel by Code and Chill.
// https://21st.dev/@codeandchill/components/corbel-sales-dashboard
import { useEffect, useId, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from 'react';
import { MotionConfig, animate, motion, useMotionValue, useMotionValueEvent, useReducedMotion, useTransform } from 'framer-motion';
import { Check, Download, Palette } from 'lucide-react';
import { createPortal } from 'react-dom';
import type { ActivityDay, MetricItem, NavItem } from '@/app/types';

const palettes = [
  ['mono', 'Mono', '#151515', '#777772', '#cccac6', '#fafafa'],
  ['pastel', 'Pastel', '#a9d2f1', '#a7e1ca', '#f1e08f', '#f6b4a3'],
  ['ocean', 'Ocean', '#194a76', '#508eca', '#8fc6d6', '#a5ebe3'],
  ['sage', 'Sage', '#285445', '#7fb495', '#bfe0c4', '#ece2a8'],
];

export function PalettePicker() {
  const root = document.documentElement;
  const [choice, choose] = useState(root.dataset.palette ?? 'mono');
  const trigger = useRef<HTMLButtonElement>(null);
  const popup = useRef<HTMLDivElement>(null);
  const id = useId();
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (!open) return;
    const menu = popup.current!;
    const position = () => {
      const rect = trigger.current!.getBoundingClientRect();
      menu.style.left = Math.max(10, Math.min(innerWidth - menu.offsetWidth - 10, rect.right - menu.offsetWidth)) + 'px';
      menu.style.top = rect.bottom + 9 + 'px';
    };
    position();
    menu.querySelector<HTMLButtonElement>('[aria-checked=true]')?.focus({preventScroll:true});
    const outside = (e: Event) => {
      if (!menu.contains(e.target as Node) && !trigger.current?.contains(e.target as Node)) setOpen(false);
    };
    window.addEventListener('resize', position);
    document.addEventListener('pointerdown', outside);
    document.addEventListener('focusin', outside);
    return () => {
      window.removeEventListener('resize', position);
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('focusin', outside);
    };
  }, [open]);
  const close = () => { setOpen(false); trigger.current?.focus(); };
  return <>
    <button type="button" className="palette-choice" ref={trigger} title="Colour palette"
      aria-label="Colour palette" aria-haspopup="menu" aria-expanded={open} aria-controls={open ? id : undefined}
      onClick={() => setOpen(!open)} onKeyDown={e => {
        if (e.key === 'ArrowDown') { e.preventDefault(); setOpen(true); }
      }}>
      <Palette size={17} aria-hidden />
    </button>
    {open && createPortal(<div id={id} ref={popup} role="menu" aria-label="Colour palette" className="palette-menu"
      onKeyDown={e => {
        const items = Array.from(e.currentTarget.querySelectorAll('button'));
        const i = items.indexOf(document.activeElement as HTMLButtonElement);
        if (e.key === 'Escape') return close();
        const n = ({ArrowDown:i+1, ArrowUp:i-1, Home:0, End:items.length-1} as Record<string,number>)[e.key];
        if (n !== undefined) { e.preventDefault(); items[(n+items.length)%items.length].focus(); }
      }}>
      <strong>Colour palette</strong>
      {palettes.map(([key,name,...colors]) => <button type="button" role="menuitemradio" key={key}
        aria-checked={choice===key} tabIndex={-1} onClick={() => {
          choose(key);
          root.dataset.palette = key;
          try { localStorage.setItem('invictus-palette',key); } catch { /* Session only */ }
          close();
        }}>
        <span aria-hidden>{colors.map(color => <i key={color} style={{background:color}} />)}</span>
        {name}{choice===key && <Check size={16} aria-hidden />}
      </button>)}
    </div>,document.body)}
  </>;
}

export function DashboardTabs({ links }: { links: NavItem[] }) {
  return <>
    <a className="brand" href="/"><img className="brandmark" src="/mark.svg" alt="" />Invictus</a>
    <nav aria-label="Primary" className="corbel-tabs">
      {links.filter(item => ['/', '/events', '/teams', '/projects', '/leaderboard'].includes(item.href))
        .map(item => <a href={item.href} key={item.href} aria-current={item.current ? 'page' : undefined}>
          {item.href === '/' ? 'Dashboard' : item.href === '/events' ? 'Events' : item.label}
        </a>)}
    </nav>
  </>;
}

const EXPO: [number, number, number, number] = [0.16, 1, 0.3, 1];
const IN_OUT: [number, number, number, number] = [0.65, 0, 0.35, 1];

export function Count({ value, format, duration = 1.2, delay = 0, className }: { value: number; format: (n: number) => string; duration?: number; delay?: number; className?: string }) {
  const reduce = useReducedMotion();
  const mv = useMotionValue(0);
  const text = useTransform(mv, (v) => format(v));
  useEffect(() => {
    if (reduce) { mv.set(value); return; }
    const c = animate(mv, value, { duration, delay, ease: [0.33, 1, 0.68, 1] });
    return () => c.stop();
  }, [value, duration, delay, reduce, mv]);
  return <motion.span className={className}>{text}</motion.span>;
}

function Segmented<T extends string>({ items, value, onChange, label, small = false, tabs = false, counts }: {
  items: { id: T; label: string }[]; value: T; onChange: (v: T) => void; label: string; small?: boolean; tabs?: boolean; counts?: Partial<Record<T, number>>;
}) {
  const i = Math.max(0, items.findIndex((x) => x.id === value));
  const onKey = (e: ReactKeyboardEvent<HTMLDivElement>) => {
    if (e.key !== "ArrowRight" && e.key !== "ArrowLeft") return;
    e.preventDefault();
    const n = (i + (e.key === "ArrowRight" ? 1 : items.length - 1)) % items.length;
    const next = items[n];
    if (!next) return;
    onChange(next.id);
    const btn = e.currentTarget.querySelectorAll("button")[n];
    btn?.focus();
  };
  return (
    <div
      role={tabs ? "tablist" : "group"}
      aria-label={label}
      onKeyDown={onKey}
      className="cb-well relative inline-grid auto-cols-fr grid-flow-col rounded-full p-[3px]"
    >
      <span className="pointer-events-none absolute inset-y-[3px] left-[3px]" style={{ width: `calc((100% - 6px) / ${items.length})` }} aria-hidden="true">
        <motion.span
          className="block h-full rounded-full bg-[var(--cb-glass-3)] shadow-[0_2px_8px_rgba(20,40,56,.1)] [.cb[data-theme=dark]_&]:bg-white/15"
          initial={false}
          animate={{ x: `${i * 100}%` }}
          transition={{ duration: 0.5, ease: EXPO }}
        />
      </span>
      {items.map((it) => {
        const on = it.id === value;
        const n = counts?.[it.id];
        return (
          <button
            key={it.id}
            type="button"
            role={tabs ? "tab" : undefined}
            aria-selected={tabs ? on : undefined}
            aria-pressed={tabs ? undefined : on}
            tabIndex={tabs && !on ? -1 : 0}
            onClick={() => onChange(it.id)}
            className={`relative z-[1] inline-flex items-center justify-center gap-1.5 whitespace-nowrap rounded-full font-semibold transition-colors ${small ? "h-7 px-[11px] text-xs" : "h-8 px-3.5 text-[12.5px]"} ${on ? "" : "cb-muted hover:text-[var(--cb-text)]"}`}
          >
            {it.label}
            {n !== undefined && (
              <span className={`min-w-5 rounded-full px-1.5 text-center text-[11px] font-semibold leading-[18px] transition-colors ${on ? "bg-[var(--cb-primary-soft)] text-[var(--cb-primary-ink)]" : "cb-well cb-faint"}`}>{n}</span>
            )}
          </button>
        );
      })}
    </div>
  );
}

const TICKS = 31;
const GAUGE_ARC = "M30 125 A90 90 0 0 1 210 125";
const TICK_LINES = Array.from({ length: TICKS }, (_, i) => {
  const a = Math.PI - (i / (TICKS - 1)) * Math.PI;
  const r1 = 104, r2 = i % 5 === 0 ? 113 : 109;
  return { x1: 120 + r1 * Math.cos(a), y1: 125 - r1 * Math.sin(a), x2: 120 + r2 * Math.cos(a), y2: 125 - r2 * Math.sin(a) };
});

/** One tweened value drives the arc, the knob, the ticks and the figure. */
function Gauge({ score, caption }: { score: number; caption: string }) {
  const id = useId().replace(/:/g, "");
  const reduce = useReducedMotion();
  const v = useMotionValue(0);
  const first = useRef(true);
  useEffect(() => {
    if (reduce) { v.set(score); return; }
    const c = animate(v, score, { duration: 1.7, delay: first.current ? 0.45 : 0, ease: IN_OUT });
    first.current = false;
    return () => c.stop();
  }, [score, reduce, v]);
  const len = useTransform(v, (x) => x / 100);
  const kx = useTransform(v, (x) => 120 + 90 * Math.cos(Math.PI - (x / 100) * Math.PI));
  const ky = useTransform(v, (x) => 125 - 90 * Math.sin(Math.PI - (x / 100) * Math.PI));
  const txt = useTransform(v, (x) => String(Math.round(x)));
  const [lit, setLit] = useState(-1);
  useMotionValueEvent(v, "change", (x) => {
    const n = x > 0.5 ? Math.round((x / 100) * (TICKS - 1)) : -1;
    setLit((p) => (p === n ? p : n));
  });
  return (
    <div className="relative mx-auto mt-0.5 w-full max-w-[290px]">
      <svg viewBox="0 0 240 136" className="block h-auto w-full overflow-visible" role="img" aria-label={`${caption}, ${score}%`}>
        <defs>
          <linearGradient id={`${id}g`} x1="0" x2="1" y1="0" y2="0">
            <stop offset="0" style={{ stopColor: "var(--cb-c2)" }} />
            <stop offset=".55" style={{ stopColor: "var(--cb-c1)" }} />
            <stop offset="1" style={{ stopColor: "var(--cb-c4)" }} />
          </linearGradient>
        </defs>
        <g>
          {TICK_LINES.map((t, i) => (
            <line key={i} x1={t.x1} y1={t.y1} x2={t.x2} y2={t.y2} stroke="var(--cb-primary)" strokeWidth={2} strokeLinecap="round" style={{ opacity: i <= lit ? 0.85 : 0.14, transition: "opacity .25s" }} />
          ))}
        </g>
        <path d={GAUGE_ARC} fill="none" stroke="var(--cb-well)" strokeWidth={16} strokeLinecap="round" />
        <motion.path d={GAUGE_ARC} fill="none" stroke={`url(#${id}g)`} strokeWidth={16} strokeLinecap="round" style={{ pathLength: len }} />
        <motion.circle r={10} cx={kx} cy={ky} fill="var(--cb-surface)" stroke="var(--cb-primary)" strokeWidth={3} />
        <motion.circle r={4} cx={kx} cy={ky} fill="var(--cb-primary)" />
      </svg>
      <div className="absolute inset-x-0 bottom-0 flex flex-col items-center gap-0.5">
        <strong className="gauge-number"><motion.span>{txt}</motion.span>%</strong>
        <small className="cb-faint">{caption}</small>
      </div>
    </div>
  );
}

type Series = Exclude<keyof ActivityDay, 'date'>;
const series: { id: Series; label: string }[] = [
  { id: 'registrations', label: 'Registrations' },
  { id: 'checkins', label: 'Check-ins' },
  { id: 'submissions', label: 'Submissions' },
];

const dateLabel = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', timeZone: 'UTC' });

export function ExportActivity({ days }: { days: ActivityDay[] }) {
  const download = () => {
    const csv = ['Date (IST),Registrations,Check-ins,First submissions',
      ...days.map(d => [d.date, d.registrations, d.checkins, d.submissions].join(','))].join('\r\n');
    const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = 'invictus-activity-' + days[days.length - 1].date + '.csv';
    a.click();
    window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  };
  return <button type="button" className="btn secondary btn-sm" onClick={download}>
    <Download size={15} aria-hidden /> Export CSV
  </button>;
}

function ActivityChart({ days }: { days: ActivityDay[] }) {
  const [scope, setScope] = useState<Series>('registrations');
  const [pinned, setPinned] = useState(days.length - 1);
  const [shown, setShown] = useState(pinned);
  const btns = useRef<(HTMLButtonElement | null)[]>([]);
  const values = days.map(day => day[scope]);
  const max = Math.max(4, Math.ceil(Math.max(...values) / 4) * 4);
  const total = values.reduce((sum, n) => sum + n, 0);
  const pin = (i: number) => {
    setPinned(i);
    setShown(i);
  };
  const onKey = (i: number, e: ReactKeyboardEvent<HTMLButtonElement>) => {
    const n = e.key === 'ArrowRight' ? i + 1 : e.key === 'ArrowLeft' ? i - 1 :
      e.key === 'Home' ? 0 : e.key === 'End' ? days.length - 1 : -1;
    if (!btns.current[n]) return;
    e.preventDefault();
    pin(n);
    btns.current[n]?.focus();
  };
  return <section className="panel cb-activity">
    <div className="cb-head">
      <h2>Activity</h2>
      <Segmented<Series> small label="Activity type" items={series} value={scope} onChange={setScope} />
    </div>
    <div className="cb-readout">
      <span><b>{total}</b> in the last {days.length} days</span>
      <output>{dateLabel.format(new Date(days[shown].date))} · {values[shown]}</output>
    </div>
    <div className="cb-plot">
      <div className="cb-axis" aria-hidden>
        {[4, 3, 2, 1, 0].map(i => <div key={i}><span>{i * max / 4}</span></div>)}
      </div>
      <div className="cb-bars" role="group" aria-label={'Daily ' + scope + ' in IST. Use the arrow keys to move between days.'}
        onPointerLeave={() => setShown(pinned)}>
        <motion.div className="cb-lens" initial={false} aria-hidden
          style={{ width: 100 / days.length + '%' }}
          animate={{ x: shown * 100 + '%' }} transition={{ duration: .45, ease: EXPO }}>
          <motion.i initial={false} animate={{ height: values[shown] * 100 / max + '%' }}
            transition={{ duration: .45, ease: EXPO }} />
        </motion.div>
        {days.map((day, i) => <button type="button" key={day.date}
          ref={el => { btns.current[i] = el; }}
          tabIndex={pinned === i ? 0 : -1}
          aria-label={day.date + ', ' + values[i] + ' ' + scope}
          aria-pressed={i === pinned}
          onPointerEnter={() => setShown(i)} onFocus={() => setShown(i)} onBlur={() => setShown(pinned)}
          onClick={() => pin(i)} onKeyDown={e => onKey(i, e)}>
          <motion.i initial={{ height: 0 }} animate={{ height: values[i] * 100 / max + '%' }}
            transition={{ duration: .65, delay: i * .018, ease: EXPO }} />
          <span>{day.date.slice(-2)}</span>
        </button>)}
      </div>
      {!total && <span className="cb-empty">No {series.find(s => s.id === scope)?.label.toLowerCase()} in this period</span>}
    </div>
  </section>;
}

function ProgressGauge({ metrics }: { metrics: MetricItem[] }) {
  const [view, setView] = useState<'teams' | 'participants'>('teams');
  const value = (icon: MetricItem['icon']) => metrics.find(m => m.icon === icon)?.value ?? 0;
  const teams = view === 'teams';
  const total = value(view);
  const done = value(teams ? 'projects' : 'checked');
  const score = total ? Math.min(100, Math.round(done / total * 100)) : 0;
  return <section className="panel cb-progress cb-ocean">
    <h2>{teams ? 'Submission rate' : 'Attendance'}</h2>
    <Gauge score={score} caption={done + ' of ' + total + (teams ? ' teams' : ' participants')} />
    <a href={teams ? '/projects' : '/teams'}>{teams ? 'Explore projects' : 'Browse teams'} →</a>
    <Segmented<'teams' | 'participants'> small label="Progress metric"
      items={[{ id: 'teams', label: 'Submissions' }, { id: 'participants', label: 'Check-ins' }]}
      value={view} onChange={setView} />
  </section>;
}

export function KeyFigures({ metrics, days }: { metrics: MetricItem[]; days: ActivityDay[] }) {
  const actions = [['Browse teams','/teams'],['View teams','/teams'],['Event schedule','/schedule'],['View projects','/projects']];
  return <div className="cb-figures">{metrics.map(({label,value}, i) => {
    const data = days.slice(-7).map(d => i === 0 ? d.registrations : i === 2 ? d.checkins : d.submissions);
    const max = Math.max(1,...data);
    const ratio = i === 1 ? metrics[3].value / Math.max(1,value) : value / Math.max(1,metrics[0].value);
    return <motion.article className={'metric cb-tile cb-' + ['sky','mint','lemon','coral'][i]} key={label}
      whileHover={{y:-3}} transition={{duration:.3}}>
      <small>{label}</small>
      <div className="figure-row">
        <strong><Count value={value} format={v => Math.round(v).toLocaleString('en-IN')} /></strong>
        {i === 1 || i === 2 ? <svg viewBox="0 0 44 44" aria-hidden>
          <circle cx="22" cy="22" r="18" strokeOpacity=".18" />
          <circle cx="22" cy="22" r="18" strokeDasharray={ratio*113.1 + ' 114'} transform="rotate(-90 22 22)" />
        </svg> : <div className="mini-bars" aria-hidden>{data.map((n,j) =>
          <i key={j} style={{height: Math.max(9,n/max*100)+'%',opacity: n ? 1 : .25}} />)}</div>}
      </div>
      <div className="figure-note">{i === 1 ? metrics[3].value + ' submitted' : i === 2 ? Math.round(ratio*100) + '% attendance' :
        data.reduce((a,b)=>a+b,0) + ' in the last 7 days'}</div>
      <a href={actions[i][1]}>{actions[i][0]} ↗</a>
    </motion.article>;
  })}</div>;
}

function ActivityBreakdown({ days }: { days: ActivityDay[] }) {
  const totals = series.map(s => days.reduce((sum, day) => sum + day[s.id], 0));
  const count = totals.reduce((a,b) => a+b, 0);
  const [selected, select] = useState<number | null>(null);
  const [detail, setDetail] = useState('');
  const peak = Math.max(1, ...days.flatMap(d => series.map(s => d[s.id])));
  return <div className="cb-breakdown">
    <section className="panel">
      <h2>Activity by day</h2>
      <div className="cb-heat">
        <span />{days.map(d => <span key={d.date}>{d.date.slice(-2)}</span>)}
        {series.map(s => <div key={s.id} className="heat-row">
          <span>{s.label}</span>
          {days.map(day => {
            const label = dateLabel.format(new Date(day.date)) + ' · ' + s.label + ' · ' + day[s.id];
            const show = () => setDetail(label);
            return <button type="button" key={day.date} aria-label={label} title={label}
              onFocus={show} onMouseEnter={show} onClick={show}
              style={{ background: 'var(--cb-heat-' + Math.ceil(4 * day[s.id] / peak) + ')' }} />;
          })}
        </div>)}
      </div>
      <small>{detail || 'Last 14 days · IST'}</small>
    </section>
    <section className="panel">
      <h2>Activity mix</h2>
      <div className="mix-body">
        <div className="mix-ring">
          <svg viewBox="0 0 100 100" aria-hidden>
            <circle cx="50" cy="50" r="41" stroke="var(--cb-well)" />
            {count > 0 && totals.map((n,i) => <motion.circle key={i} cx="50" cy="50" r="41"
              stroke={'var(--cb-c' + (i+1) + ')'} pathLength="100"
              strokeDashoffset={-totals.slice(0,i).reduce((a,b)=>a+b,0)*100/count}
              strokeDasharray={n*100/count + ' 100'} animate={{opacity:selected === null || selected === i ? 1 : .25}} />)}
          </svg>
          <b>{selected === null ? count : totals[selected]}</b>
        </div>
        <div>{series.map((s,i) => <button type="button" key={s.id} aria-pressed={selected === i}
          onClick={() => select(selected === i ? null : i)}>
          <i style={{background:'var(--cb-c' + (i+1) + ')'}} />{s.label}<b>{totals[i]}</b>
        </button>)}</div>
      </div>
    </section>
  </div>;
}

export function CorbelDashboard({ days, metrics }: { days: ActivityDay[]; metrics: MetricItem[] }) {
  return <MotionConfig reducedMotion="user">
    <div className="cb">
      <ProgressGauge metrics={metrics} />
      <ActivityChart days={days} />
      <ActivityBreakdown days={days} />
    </div>
  </MotionConfig>;
}
