import { useEffect, useState } from 'react';
import {
  ArrowRight,
  CalendarDays,
  CalendarPlus,
  Clock3,
  MapPin,
  Trophy,
  Users,
} from 'lucide-react';
import { EmptyState, MetricsGrid, StatusBadge } from '@/components/primitives';
import { GlassReveal } from '@/components/ui/glass-reveal';
import { CorbelDashboard, ExportActivity, KeyFigures } from '@/components/ui/corbel-dashboard';
import { cn, formatIstToday } from './data';
import { Shortcuts } from './navigation';
import type { HomeBanner, HomeData, NavItem } from './types';

export function Countdown({ deadline }: { deadline: number }) {
  const remaining = () => Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
  const [left, setLeft] = useState(remaining);

  useEffect(() => {
    const id = window.setInterval(() => {
      const next = remaining();
      setLeft(next);
      if (next <= 0) window.clearInterval(id);
    }, 1000);
    return () => window.clearInterval(id);
  }, [deadline]);

  if (left <= 0) {
    return <p className="countdown-fallback">Submissions closed</p>;
  }

  const values = [
    Math.floor(left / 86400),
    Math.floor(left / 3600) % 24,
    Math.floor(left / 60) % 60,
    left % 60,
  ];
  return (
    <div id="countdown" role="timer" className="countdown-grid" aria-label="Time until submissions close">
      {['Days', 'Hours', 'Minutes', 'Seconds'].map((unit, i) => (
        <span key={unit} className="countdown-cell">
          <strong>{String(values[i]).padStart(2, '0')}</strong>
          <small>{unit}</small>
        </span>
      ))}
    </div>
  );
}

function Banner({ banner }: { banner: HomeBanner }) {
  return (
    <section className="event-spotlight">
      {banner.cover ? (
        <img className="custom-art" src={banner.cover} alt="" />
      ) : (
        <div className="spotlight-mark"><GlassReveal /></div>
      )}
      <div className="spotlight-copy">
        <span className="dusk-label" data-open={String(banner.open)}>
          {banner.status}
        </span>
        <h2>{banner.title}</h2>
        {banner.description && <p>{banner.description}</p>}
        {(banner.date || banner.team || banner.venue) && (
          <div className="dusk-info">
            {banner.date && (
              <span>
                <CalendarDays size={16} aria-hidden />
                {banner.date}
              </span>
            )}
            {banner.team && (
              <span>
                <Users size={16} aria-hidden />
                {banner.team}
              </span>
            )}
            {banner.venue && (
              <span>
                <MapPin size={16} aria-hidden />
                {banner.venue}
              </span>
            )}
          </div>
        )}
      </div>
      <div className="spotlight-actions">
        {banner.links.map((link, i) => (
          <a
            className={cn('btn', 'btn-sm', i > 0 && 'secondary')}
            key={`${link.href}-${link.label}`}
            href={link.href}
            download={link.download || undefined}
          >
            {link.label}
            {i === 0 && <ArrowRight size={17} aria-hidden />}
          </a>
        ))}
      </div>
    </section>
  );
}

export function DashboardView({ data, links }: { data: HomeData; links: NavItem[] }) {
  const date = formatIstToday();
  return (
    <>
      <div className="home-heading">
        <h1>Overview</h1>
        <span>
          <CalendarDays size={16} aria-hidden />
          {date}
        </span>
        {!!data.activity?.length && <ExportActivity days={data.activity} />}
      </div>
      {data.banner && !data.metrics && <Banner banner={data.banner} />}
      {data.banner && data.metrics && <div className="competition-bar">
        <div className="spotlight-mark"><GlassReveal /></div>
        <strong>{data.banner.title}</strong>
        <small>{data.banner.status}</small>
        {data.banner.links.map(link => <a key={link.href} className="btn secondary btn-sm" href={link.href}
          download={link.download || undefined}>{link.label}</a>)}
      </div>}
      {data.competition && data.banner?.kind !== 'judged' && <h2 className="competition-name">{data.competition}</h2>}
      {data.metrics && !!data.metrics.length && (data.activity
        ? <KeyFigures metrics={data.metrics} days={data.activity} />
        : <MetricsGrid items={data.metrics} />)}
      {data.metrics && !!data.activity?.length && <CorbelDashboard days={data.activity} metrics={data.metrics} />}
      {data.metrics && data.banner && <div className="competition-details">
        {data.banner.cover && <img alt="" src={data.banner.cover} />}
        {[data.banner.description, data.banner.date, data.banner.team, data.banner.venue].filter(Boolean).join(' · ')}
      </div>}
      {(data.summary || data.tracks.length > 0) && (
        <section className="panel event-summary">
          <h2>About the hackathon</h2>
          {data.summary && <p className="prose">{data.summary}</p>}
          {data.tracks.length > 0 && (
            <div className="chip-row">
              {data.tracks.map(track => (
                <StatusBadge key={track} tone="accent">
                  {track}
                </StatusBadge>
              ))}
            </div>
          )}
        </section>
      )}
      {data.secondaryCompetition && (
        <section className="panel extra-event">
          <div className="extra-event-copy">
            <span className="extra-event-icon" aria-hidden>
              <Trophy size={19} />
            </span>
            <div>
              <div className="actions">
                <h2>{data.secondaryCompetition.title}</h2>
                <StatusBadge
                  tone={
                    data.secondaryCompetition.published
                      ? 'good'
                      : data.secondaryCompetition.open
                        ? 'accent'
                        : 'warn'
                  }
                >
                  {data.secondaryCompetition.published
                    ? 'Results published'
                    : data.secondaryCompetition.open
                      ? 'Submissions open'
                      : 'Judging'}
                </StatusBadge>
              </div>
              <small>Deadline · {data.secondaryCompetition.deadline}</small>
            </div>
          </div>
          <a className="btn secondary btn-sm" href="/hackathon">
            Open hackathon <ArrowRight size={15} aria-hidden />
          </a>
        </section>
      )}
      <div className={cn('home-columns', !data.events.length && 'home-columns-balanced')}>
        <section className="panel home-events">
          <div className="section-head">
            <h2>Campus events</h2>
            <a href="/events" className="textlink">
              View all <ArrowRight size={15} aria-hidden />
            </a>
          </div>
          {data.events.map(ev => (
            <a key={ev.href} href={ev.href} className="home-event">
              {ev.cover ? (
                <img src={ev.cover} alt="" loading="lazy" />
              ) : (
                <span className="event-day" aria-hidden>
                  {ev.month}
                  <b>{ev.day}</b>
                </span>
              )}
              <div className="home-event-copy">
                <strong>{ev.title}</strong>
                <small>
                  {ev.category} · {ev.venue}
                </small>
              </div>
              <small className="home-event-time">
                <Clock3 size={14} aria-hidden />
                {ev.time} IST
              </small>
            </a>
          ))}
          {!data.events.length && (
            <EmptyState
              compact
              icon={<CalendarPlus size={30} strokeWidth={1.6} />}
              title="No campus events yet"
              description={
                data.canCreateEvent
                  ? 'Draft a fest, tournament or workshop and share one link with students.'
                  : 'New events will appear here when organisers publish them.'
              }
              action={
                data.canCreateEvent ? (
                  <a className="btn secondary btn-sm" href="/organiser/events/new">
                    Create a campus event <ArrowRight size={15} aria-hidden />
                  </a>
                ) : undefined
              }
            />
          )}
        </section>
        <Shortcuts links={links} />
      </div>
    </>
  );
}
