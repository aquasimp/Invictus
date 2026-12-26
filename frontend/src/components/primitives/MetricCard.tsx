import {
  Award,
  CheckCheck,
  ClipboardCheck,
  FolderKanban,
  UserRoundCheck,
  Users,
  UsersRound,
  type LucideIcon,
} from 'lucide-react';
import type { MetricItem } from '@/app/types';
import { cn } from '@/app/data';

const iconMap: Record<MetricItem['icon'], LucideIcon> = {
  participants: UsersRound,
  teams: Users,
  checked: UserRoundCheck,
  projects: FolderKanban,
  registered: CheckCheck,
  award: Award,
  reviews: ClipboardCheck,
};

export function MetricCard({ item, index = 0 }: { item: MetricItem; index?: number }) {
  const Icon = iconMap[item.icon] ?? Users;
  const tone = item.tone ?? (['violet', 'blue', 'mint', 'orange'][index % 4] as NonNullable<MetricItem['tone']>);
  return (
    <div className={cn('metric', `metric-${tone}`)}>
      <span>
        <Icon aria-hidden size={21} />
      </span>
      <div>
        <small>{item.label}</small>
        <strong>{item.value}</strong>
      </div>
    </div>
  );
}

export function MetricsGrid({ items, className }: { items: MetricItem[]; className?: string }) {
  return (
    <div className={cn('metrics', className)}>
      {items.map((item, i) => (
        <MetricCard key={item.label} item={item} index={i} />
      ))}
    </div>
  );
}
