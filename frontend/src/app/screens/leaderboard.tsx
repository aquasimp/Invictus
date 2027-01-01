import { useEffect, useRef, useState } from 'react';
import { RefreshCw, Trophy } from 'lucide-react';
import { DataTable, StatusBadge, type DataColumn } from '@/components/primitives';
import { cn } from '../data';
import type { LeaderboardData, LeaderboardRow } from '../types';

/**
 * React-owned live leaderboard view. Replaces static/live.js with explicit
 * JSON contract refresh, visibility awareness, score-change highlights and cleanup.
 */
export function LeaderboardView({ initial }: { initial: LeaderboardData }) {
  const [data, setData] = useState<LeaderboardData>(initial);
  const [changedIds, setChangedIds] = useState<Set<number>>(new Set());
  const [lastUpdated, setLastUpdated] = useState<Date>(new Date());
  const [refreshing, setRefreshing] = useState(false);
  const prevScores = useRef(new Map(initial.rows.map(r => [r.teamId, r.scoreText])));

  useEffect(() => {
    if (data.published) return;
    let active = true;
    let controller: AbortController | null = null;
    let timer: number | undefined;
    let busy = false;

    const refresh = async () => {
      if (!active || document.hidden || busy) return;
      busy = true;
      setRefreshing(true);
      controller = new AbortController();
      try {
        const response = await fetch('/leaderboard', {
          cache: 'no-store',
          signal: controller.signal,
        });
        if (!response.ok) return;
        const html = await response.text();
        const doc = new DOMParser().parseFromString(html, 'text/html');
        const holder = doc.querySelector<HTMLInputElement>('#leaderboard-payload');
        if (!holder?.value) return;
        const next = JSON.parse(holder.value) as LeaderboardData;
        if (!active) return;

        const updates = new Set<number>();
        for (const row of next.rows) {
          if (prevScores.current.get(row.teamId) !== row.scoreText) {
            updates.add(row.teamId);
          }
        }
        prevScores.current = new Map(next.rows.map(r => [r.teamId, r.scoreText]));
        setData(next);
        setLastUpdated(new Date());
        if (updates.size > 0) {
          setChangedIds(updates);
          window.setTimeout(() => {
            if (active) setChangedIds(new Set());
          }, 1300);
        }
        if (next.published) {
          const title = document.querySelector<HTMLElement>('.pageheading h1, .iv-page-header h1');
          const sub = document.querySelector<HTMLElement>('.pageheading p, .iv-page-subtitle');
          if (title) title.textContent = 'Final results';
          if (sub) sub.textContent = next.subtitle;
          document.title = 'Final results · Invictus Event Manager';
          window.clearInterval(timer);
        }
      } catch {
        // Keep last received standings on transient network interruptions.
      } finally {
        busy = false;
        if (active) setRefreshing(false);
      }
    };

    timer = window.setInterval(refresh, 30000);
    const onVisibility = () => {
      if (!document.hidden) void refresh();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      active = false;
      controller?.abort();
      if (timer) window.clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [data.published]);

  const columns: DataColumn<LeaderboardRow>[] = [
    {
      key: 'rank',
      header: 'Rank',
      render: row => (
        <span
          className={cn(
            'rank-badge',
            row.rank === 1 && 'rank-1',
            row.rank === 2 && 'rank-2',
            row.rank === 3 && 'rank-3',
          )}
        >
          {row.rank === 0 ? '—' : `#${row.rank}`}
        </span>
      ),
    },
    {
      key: 'team',
      header: 'Team & project',
      render: row => (
        <div className="iv-lb-team">
          <div className="actions">
            <strong>{row.team}</strong>
            {row.award && <StatusBadge tone="good" icon={<Trophy size={12} aria-hidden />}>{row.award}</StatusBadge>}
          </div>
          <small>{row.title}</small>
        </div>
      ),
    },
    {
      key: 'score',
      header: 'Score / 100',
      align: 'right',
      render: row =>
        row.rank > 0 && row.score != null ? (
          <span className="score-cell">
            <strong>{row.scoreText}</strong>
            <progress className="meter meter-sm" aria-hidden="true" max={100} value={row.score} />
          </span>
        ) : (
          <span className="muted">Pending</span>
        ),
    },
    {
      key: 'reviews',
      header: 'Reviews',
      align: 'right',
      render: row => (
        <StatusBadge tone={data.panel > 0 && row.reviews === data.panel ? 'good' : 'neutral'}>
          {row.reviews} / {data.panel}
        </StatusBadge>
      ),
    },
  ];

  const updatedLabel = new Intl.DateTimeFormat('en-IN', {
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    timeZone: 'Asia/Kolkata',
  }).format(lastUpdated);

  return (
    <section className="panel standings" id="standings" data-final={String(data.published)}>
      <div className="panel-head">
        <div>
          <h2>Team standings</h2>
          {!data.published && (
            <small className="iv-lb-sync">
              <RefreshCw size={12} className={cn(refreshing && 'iv-spin')} aria-hidden />
              Auto-updates every 30s · last checked {updatedLabel} IST
            </small>
          )}
        </div>
        <StatusBadge tone={data.published ? 'good' : 'accent'}>
          {data.published ? 'Final results' : 'Provisional'}
        </StatusBadge>
      </div>
      <DataTable
        rows={data.rows}
        columns={columns}
        rowKey={row => row.teamId}
        rowAttrs={row => ({ 'data-team': row.teamId })}
        rowClassName={row => (changedIds.has(row.teamId) ? 'changed' : undefined)}
        searchPlaceholder="Filter teams or projects…"
        searchText={row => `${row.team} ${row.title} ${row.award ?? ''}`}
        emptyTitle="No submissions yet"
        emptyDescription="Standings will appear after the first team submits a project."
        caption="Team standings"
      />
      <p className="section-space iv-tie-note">{data.tieBreakText}</p>
    </section>
  );
}
