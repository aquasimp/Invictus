import { useState } from 'react';
import { CalendarX2, LayoutGrid, Search, Tags, X } from 'lucide-react';
import { EmptyState, EventCard } from '@/components/primitives';
import type { CampusEventItem } from '@/app/types';

export function readEvents(host: Element): CampusEventItem[] {
  return Array.from(host.querySelectorAll<HTMLElement>('[data-event-category]'), card => {
    const [date, venue] = card.querySelectorAll('.campus-meta span');
    const href = card.querySelector('a')?.getAttribute('href') ?? '';
    return {
      href,
      slug: href.split('/').filter(Boolean).pop() ?? '',
      title: card.querySelector('h2')?.textContent ?? '',
      category: card.dataset.eventCategory ?? '',
      date: date?.textContent ?? '',
      venue: venue?.textContent ?? '',
      cover: card.querySelector('img')?.src ?? null,
    };
  });
}

export function EventFilter({ events }: { events: CampusEventItem[] }) {
  const [selected, setSelected] = useState('');
  const [query, setQuery] = useState('');
  const categories = [...new Set(events.map(event => event.category))].sort((a, b) => a.localeCompare(b));
  const needle = query.toLowerCase().trim();
  const visible = events.filter(
    event =>
      (!selected || event.category === selected) &&
      (!needle ||
        [event.title, event.venue, event.category].some(value =>
          value.toLowerCase().includes(needle),
        )),
  );

  return (
    <>
      <div className="event-filter">
        <label className="event-search">
          <Search size={17} aria-hidden />
          <input
            type="search"
            aria-label="Search campus events"
            placeholder="Search events or venues"
            value={query}
            onChange={e => setQuery(e.target.value)}
          />
          {query && (
            <button
              type="button"
              className="iv-search-clear"
              aria-label="Clear search"
              onClick={() => setQuery('')}
            >
              <X size={14} aria-hidden />
            </button>
          )}
        </label>
        <span className="event-filter-count" aria-live="polite">
          {visible.length} {visible.length === 1 ? 'event' : 'events'}
        </span>
        {categories.length > 1 && (
          <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Filter campus events by type">
            <button
              className="event-filter-chip"
              type="button"
              aria-pressed={!selected}
              onClick={() => setSelected('')}
            >
              <LayoutGrid size={15} aria-hidden /> All events
            </button>
            {categories.map(category => (
              <button
                className="event-filter-chip"
                key={category}
                type="button"
                aria-pressed={selected === category}
                onClick={() => setSelected(category)}
              >
                <Tags size={15} aria-hidden />
                {category}
              </button>
            ))}
          </div>
        )}
      </div>
      {visible.length > 0 ? (
        <div className="grid section-space">
          {visible.map(event => (
            <EventCard key={event.href} event={event} />
          ))}
        </div>
      ) : (
        <section className="panel section-space">
          <EmptyState
            compact
            icon={<CalendarX2 size={28} strokeWidth={1.6} />}
            title="No matching events"
            description="Try a different venue, category or search term."
            action={
              <button
                type="button"
                className="secondary"
                onClick={() => {
                  setQuery('');
                  setSelected('');
                }}
              >
                Clear filters
              </button>
            }
          />
        </section>
      )}
    </>
  );
}
