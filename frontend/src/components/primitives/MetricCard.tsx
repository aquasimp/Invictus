import { Award, CheckCheck, ClipboardCheck, FolderKanban, UserRoundCheck, Users, UsersRound } from 'lucide-react';
import type { ActivityDay, MetricItem } from '@/app/types';
import { cn } from '@/app/data';
import { Count } from '@/components/ui/corbel-dashboard';

const cards = {
  participants: [UsersRound, 'sky', '/teams', 'Browse teams'],
  teams: [Users, 'mint', '/teams', 'View teams'],
  checked: [UserRoundCheck, 'lemon', '/schedule', 'Event schedule'],
  projects: [FolderKanban, 'coral', '/projects', 'View projects'],
  registered: [CheckCheck, 'sky', '/events', 'Browse events'],
  award: [Award, 'lemon', '/leaderboard', 'Leaderboard'],
  reviews: [ClipboardCheck, 'mint', '/projects', 'View projects'],
} as const;

const formatTotal = (n: number) => Math.round(n).toLocaleString('en-IN');
type Totals = Partial<Record<MetricItem['icon'], number>>;

export function MetricCard({ item, totals, days }: {
  item: MetricItem; totals: Totals; days: ActivityDay[];
}) {
  const { icon, label, value } = item;
  const [Icon, tone, href, action] = cards[icon];
  const series = icon === 'participants' ? 'registrations' : icon === 'projects' ? 'submissions' : null;
  const data = series ? days.slice(-7).map(day => day[series]) : [];
  const peak = Math.max(1, ...data);
  const part = icon === 'teams' ? totals.projects : icon === 'checked' ? value : undefined;
  const whole = icon === 'teams' ? value : totals.participants;
  const ratio = whole && part != null ? Math.min(1, Math.max(0, part / whole)) : null;
  let note = '';
  if (icon === 'teams' && part != null) note = formatTotal(part) + ' submitted';
  if (icon === 'checked' && ratio != null) note = Math.round(ratio * 100) + '% attendance';
  if (data.length) note = formatTotal(data.reduce((sum, n) => sum + n, 0)) + ' in ' + data.length + ' days';

  return <article className={'metric cb-tile cb-' + tone} data-metric={icon}>
    <div className="figure-label"><small>{label}</small><Icon size={17} aria-hidden /></div>
    <div className="figure-row">
      <strong aria-label={formatTotal(value)}><Count value={value} format={formatTotal} duration={.8} /></strong>
      {ratio != null && <svg viewBox="0 0 44 44" aria-hidden>
        <circle cx="22" cy="22" r="18" strokeOpacity=".18" />
        <circle cx="22" cy="22" r="18" pathLength="100" strokeDasharray={ratio * 100 + ' 100'} transform="rotate(-90 22 22)" />
      </svg>}
      {!!data.length && <div className="mini-bars" aria-hidden>{data.map((n, i) =>
        <i key={i} style={{height: Math.max(9, n / peak * 100) + '%', opacity: n ? 1 : .25}} />)}</div>}
    </div>
    {note && <div className="figure-note">{note}</div>}
    <a href={href}>{action} <span aria-hidden>↗</span></a>
  </article>;
}

export function MetricsGrid({ items, days = [], className }: {
  items: MetricItem[]; days?: ActivityDay[]; className?: string;
}) {
  const totals: Totals = {};
  for (const { icon, value } of items) totals[icon] = value;
  return <div className={cn('cb-figures', className)}>
    {items.map(item => <MetricCard key={item.icon} item={item} totals={totals} days={days} />)}
  </div>;
}
