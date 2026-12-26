import {
  ArrowRight,
  CalendarDays,
  Clock3,
  Download,
  MapPin,
  ShieldCheck,
  Trophy,
  UsersRound,
} from 'lucide-react';
import { EmptyState, MetricsGrid, StatusBadge, Timeline } from '@/components/primitives';
import { Campus } from '../campus';
import { Countdown } from '../dashboard';
import type { HackathonData } from '../types';

export function HackathonOverview({ data }: { data: HackathonData }) {
  return (
    <>
      <section className="hero iv-hack-hero">
        <div className="hero-inner">
          <div className="hero-copy">
            <span className={data.open ? 'hero-phase phase-live' : 'hero-phase'}>{data.status}</span>
            <h1>{data.title}</h1>
            <p className="hero-lead prose">{data.description}</p>
            {data.tracks.length > 0 && (
              <div className="chip-row iv-hack-tracks">
                {data.tracks.map(track => (
                  <StatusBadge key={track} tone="accent">
                    {track}
                  </StatusBadge>
                ))}
              </div>
            )}
            <div className="hero-actions">
              <a className="hero-action" href={data.primaryAction.href}>
                <span>{data.primaryAction.label}</span>
                <ArrowRight size={16} aria-hidden />
              </a>
              {data.secondaryActions.map(action => (
                <a className="hero-ghost" key={action.href} href={action.href}>
                  {action.label}
                </a>
              ))}
              {data.brochureHref && (
                <a className="hero-ghost" href={data.brochureHref} download>
                  <Download size={15} aria-hidden />
                  <span>Brochure</span>
                </a>
              )}
            </div>
          </div>

          <div className="hero-aside">
            <div className="iv-hack-media">
              {data.cover ? (
                <img className="iv-hack-cover-img" src={data.cover} alt="" />
              ) : (
                <Campus />
              )}
            </div>
            <section className="hero-card" aria-labelledby="event-status">
              <h2 id="event-status" className="hero-card-title">
                <Clock3 size={17} aria-hidden />
                <span>{data.open ? 'Submission countdown' : 'Event status'}</span>
              </h2>
              {data.open ? (
                <Countdown deadline={data.deadlineMs} />
              ) : (
                <p className="countdown-fallback">
                  {data.published ? 'Results final' : 'Submissions closed'}
                </p>
              )}
              <dl className="hero-details">
                <div className="hero-detail">
                  <CalendarDays size={16} aria-hidden />
                  <dt>Submission deadline</dt>
                  <dd>{data.deadlineText}</dd>
                </div>
                {data.venue && (
                  <div className="hero-detail">
                    <MapPin size={16} aria-hidden />
                    <dt>Venue</dt>
                    <dd>{data.venue}</dd>
                  </div>
                )}
                <div className="hero-detail">
                  <Trophy size={16} aria-hidden />
                  <dt>Judging rubric</dt>
                  <dd>{data.rubricText}</dd>
                </div>
                {data.eligibility.length > 0 && (
                  <div className="hero-detail">
                    <ShieldCheck size={16} aria-hidden />
                    <dt>Eligibility</dt>
                    {data.eligibility.map(line => (
                      <dd key={line}>{line}</dd>
                    ))}
                  </div>
                )}
                <div className="hero-detail">
                  <UsersRound size={16} aria-hidden />
                  <dt>Team size &amp; deck</dt>
                  <dd>{data.teamSizeText}</dd>
                </div>
              </dl>
            </section>
          </div>
        </div>
      </section>

      <MetricsGrid items={data.metrics} />

      <div className="columns">
        <section className="panel">
          <div className="panel-head">
            <h2>Event schedule</h2>
            <a href="/schedule">
              Full schedule <ArrowRight size={15} aria-hidden />
            </a>
          </div>
          <Timeline steps={data.timeline} />
          {data.sessions.length > 0 && (
            <ul className="iv-session-list section-space">
              {data.sessions.map(session => (
                <li className="iv-session-item" key={`${session.title}-${session.time}`}>
                  <div className="actions">
                    <StatusBadge tone="neutral">{session.time}</StatusBadge>
                    <StatusBadge tone="accent">{session.kind}</StatusBadge>
                  </div>
                  <strong>{session.title}</strong>
                  {session.location && <small>{session.location}</small>}
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="panel">
          <div className="panel-head">
            <h2>Announcements</h2>
            <a href="/announcements">
              View all <ArrowRight size={15} aria-hidden />
            </a>
          </div>
          {data.notices.length > 0 ? (
            data.notices.map(notice => (
              <article className="notice" key={`${notice.title}-${notice.posted}`}>
                <div className="notice-meta">
                  <span className="tag">{notice.category}</span>
                  <time>{notice.posted}</time>
                </div>
                <h3>{notice.title}</h3>
                <p className="prose">{notice.body}</p>
              </article>
            ))
          ) : (
            <EmptyState
              compact
              title="No announcements yet"
              description="The organising desk has not posted an update yet."
            />
          )}
        </section>
      </div>
    </>
  );
}
