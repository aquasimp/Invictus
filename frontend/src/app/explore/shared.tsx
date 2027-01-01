import { useState, type ReactNode } from 'react';
import {
  ArrowUpRight,
  Bookmark,
  Building2,
  Check,
  ChevronLeft,
  Clock3,
  Copy,
  ExternalLink,
  GraduationCap,
  Lightbulb,
  MapPin,
  PencilRuler,
  Trophy,
  UsersRound,
  CalendarPlus,
  type LucideIcon,
} from 'lucide-react';
import { copyText } from '../data';
import { Pattern } from './art';
import {
  badge,
  calendar,
  itemUrl,
  login,
  tour,
  matched,
  stamp,
  tags,
  type Context,
  type Item,
  type Profile,
  type Appointment,
} from './model';

export function Heading({ title, sub, children }: { title: string; sub?: string; children?: ReactNode }) {
  return (
    <div className="xp-heading">
      <div>
        <h1>{title}</h1>
        {sub && <p>{sub}</p>}
      </div>
      {children}
    </div>
  );
}
export function Empty({ children }: { children: ReactNode }) {
  return <div className="xp-empty">{children}</div>;
}
export function Back({ href = '/explore', label = 'Explore' }: { href?: string; label?: string }) {
  return (
    <a className="xp-back" href={href}>
      <ChevronLeft size={16} />
      {label}
    </a>
  );
}
export function Join({ title = 'Sign in to continue' }: { title?: string }) {
  if (tour) return (
    <div className="xp-stack">
      <h3>Try the participant demo</h3>
      <p>Use the sample workspace in this tab. Nothing is submitted to a real organisation.</p>
      <div><button type="button" onClick={() => tour?.start()}>Start demo</button></div>
    </div>
  );
  return (
    <div className="xp-stack">
      <h3>{title}</h3>
      <div className="xp-row">
        <a className="xp-btn" href={login(true)}>
          Create account
        </a>
        <a className="xp-btn alt" href={login()}>
          Sign in
        </a>
      </div>
    </div>
  );
}
export function External({ url, children }: { url: string; children: ReactNode }) {
  return (
    <a className="xp-link" href={url} target="_blank" rel="noopener noreferrer">
      {children} <ExternalLink size={14} />
    </a>
  );
}
export function Share({ url }: { url?: string }) {
  const [state, set] = useState('');
  const href = url ? location.origin + url : location.href;
  return (
    <>
      <button
        type="button"
        className="alt"
        onClick={async () => set((await copyText(href)) ? 'Copied' : 'manual')}
      >
        {state === 'Copied' ? <Check size={15} /> : <Copy size={15} />}
        {state === 'Copied' ? 'Copied' : 'Copy link'}
      </button>
      {state === 'manual' && (
        <input aria-label="Share link" readOnly value={href} onFocus={(e) => e.target.select()} />
      )}
    </>
  );
}
export function AddCalendar({ entry }: { entry: Appointment }) {
  return (
    <button type="button" className="alt" onClick={() => calendar(entry)}>
      <CalendarPlus size={16} />
      Add to calendar
    </button>
  );
}
export function Pills({ value, highlights = [] }: { value: string; highlights?: string[] }) {
  return (
    <div className="xp-row xp-pills">
      {tags(value).map((t) => (
        <span className={highlights.includes(t) ? 'is-hit' : ''} key={t}>
          {highlights.includes(t) && <Check size={13} />}
          {t}
        </span>
      ))}
    </div>
  );
}
export function Badges({ ctx, p }: { ctx: Context; p: Profile }) {
  return (
    <div className="xp-row xp-pills">
      {p.badges.map((k) => (
        <a key={k} className="is-hit" href={itemUrl('lab-' + k)}>
          <Check size={14} />
          {badge(ctx.data, k)} · 3/3
        </a>
      ))}
    </div>
  );
}
export function Save({ ctx, item }: { ctx: Context; item: Item }) {
  const saved = ctx.saved.includes(item.key);
  const label = (saved ? 'Unsave ' : 'Save ') + item.title;
  return (
    <button
      type="button"
      className="xp-save"
      aria-pressed={saved}
      title={label}
      aria-label={label}
      disabled={ctx.busy}
      onClick={() => ctx.toggle(item.key)}
    >
      <Bookmark size={17} fill={saved ? 'currentColor' : 'none'} />
    </button>
  );
}
const icons: Record<string, LucideIcon> = {
  Hackathon: Trophy,
  Competition: Trophy,
  Mentorship: UsersRound,
  Practice: GraduationCap,
  Challenge: PencilRuler,
  Internship: Lightbulb,
  Workshop: GraduationCap,
  Scholarship: GraduationCap,
};
export function Cover({ item }: { item: Item }) {
  const Icon = icons[item.kind] || Building2;
  return (
    <div
      className="xp-cover"
      data-kind={item.kind}
      data-seed={Array.from(item.title).reduce((a, c) => a + c.charCodeAt(0), 0) % 6}
    >
      {item.image ? <img src={item.image} alt="" /> : <Pattern seed={item.title} />}
      <span>
        <Icon size={16} />
        {item.kind}
      </span>
    </div>
  );
}
export function Card({ item, ctx }: { item: Item; ctx: Context }) {
  const hits = matched(ctx.data, item);
  const response = ctx.data.applications?.find((a) => a.listing === item.listing?.id);
  const score = ctx.data.scores?.find((s) => s.track === item.lesson?.key);
  const time = item.closed
    ? 'Closed'
    : item.when
      ? (item.kind === 'Campus' ? 'Starts ' : 'By ') + stamp(item.when, true)
      : item.meta;
  return (
    <article className="xp-card">
      <Cover item={item} />
      <Save ctx={ctx} item={item} />
      <div className="xp-inside">
        <div className="xp-row xp-between">
          <small>{item.company}</small>
          {response ? (
            <b className="xp-status">{response.stage}</b>
          ) : score ? (
            <b className="xp-status">Best {score.best}/3</b>
          ) : hits.length > 0 ? (
            <b className="xp-status">
              {hits.length}/{tags(item.skills).length} skills
            </b>
          ) : null}
        </div>
        <h3>
          <a href={itemUrl(item.key)}>{item.title}</a>
        </h3>
        <p className="xp-info">
          <MapPin size={14} />
          {[item.mode, item.listing?.location].filter(Boolean).join(' · ')}
          {item.when && <> · {item.meta}</>}
        </p>
        <Pills value={tags(item.skills).slice(0, 3).join(',')} highlights={hits} />
        <div className="xp-foot">
          <span>
            <Clock3 size={14} />
            {time}
          </span>
          <ArrowUpRight size={19} />
        </div>
      </div>
    </article>
  );
}
export function Grid({ ctx, items }: { ctx: Context; items: Item[] }) {
  return (
    <div className="xp-grid">
      {items.map((item) => (
        <Card item={item} ctx={ctx} key={item.key} />
      ))}
    </div>
  );
}
