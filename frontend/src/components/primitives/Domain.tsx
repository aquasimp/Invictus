import { ArrowRight, CalendarDays, Check, MapPin } from 'lucide-react';
import type { CampusEventItem, TimelineStep } from '@/app/types';
import { cn } from '@/app/data';
import { StatusBadge } from './StatusBadge';

export function EventCard({ event }: { event: CampusEventItem }) {
  return (
    <article className="card card-hover campus-card iv-event-card" data-event-category={event.category}>
      {event.cover ? (
        <div className="iv-event-cover-wrap">
          <img src={event.cover} className="event-cover" loading="lazy" alt="" />
        </div>
      ) : (
        <div className="iv-event-cover-placeholder" aria-hidden>
          <CalendarDays size={28} strokeWidth={1.5} />
          <span>{event.category}</span>
        </div>
      )}
      <div className="iv-event-card-body">
        <StatusBadge tone="accent">{event.category}</StatusBadge>
        <h2>{event.title}</h2>
        <p className="campus-meta">
          <CalendarDays size={15} aria-hidden />
          <span>{event.date} IST</span>
        </p>
        <p className="campus-meta">
          <MapPin size={15} aria-hidden />
          <span>{event.venue}</span>
        </p>
        <a className="textlink iv-event-link" href={event.href} aria-label={'View event · ' + event.title}>
          <span>View event</span>
          <ArrowRight size={15} aria-hidden />
        </a>
      </div>
    </article>
  );
}

export function Timeline({ steps }: { steps: TimelineStep[] }) {
  return (
    <div className="timeline">
      {steps.map(step => (
        <div key={step.label} className={cn('step', step.state)}>
          <i>{step.state === 'done' && <Check size={12} strokeWidth={2.5} aria-hidden />}</i>
          <div>
            <strong>{step.label}</strong>
            <small>{step.detail}</small>
          </div>
          <span className="stepbadge">{step.badge}</span>
        </div>
      ))}
    </div>
  );
}

export interface TabItem {
  label: string;
  href: string;
  active: boolean;
  count?: number;
}

export function TabsBar({ label, tabs }: { label: string; tabs: TabItem[] }) {
  return (
    <nav className="tab-bar" aria-label={label}>
      {tabs.map(tab => (
        <a
          key={tab.href}
          className={cn('tab-link', tab.active && 'is-active')}
          href={tab.href}
          aria-current={tab.active ? 'page' : undefined}
        >
          <span>{tab.label}</span>
          {tab.count != null && <span className="pill">{tab.count}</span>}
        </a>
      ))}
    </nav>
  );
}

export function SkeletonBlock({ className }: { className?: string }) {
  return <span className={cn('skeleton-bar', className)} aria-hidden />;
}
