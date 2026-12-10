import { useState } from 'react';
import { LayoutGrid, Tags } from 'lucide-react';

export function EventFilter({ cards, categories }: { cards: HTMLElement[]; categories: string[] }) {
  const [selected, setSelected] = useState('');
  const visible = selected ? cards.filter(card => card.dataset.eventCategory === selected).length : cards.length;

  function select(next: string) {
    setSelected(next);
    for (const card of cards) card.hidden = !!next && card.dataset.eventCategory !== next;
  }

  return <div className="event-filter">
    <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Filter campus events by type">
      <button className="event-filter-chip" type="button" aria-pressed={!selected} onClick={() => select('')}>
        <LayoutGrid size={15} aria-hidden /> All events
      </button>
      {categories.map(category => <button className="event-filter-chip" key={category} type="button"
        aria-pressed={selected === category} onClick={() => select(category)}><Tags size={15} aria-hidden /> {category}</button>)}
    </div>
    <span className="event-filter-count" aria-live="polite">{visible} {visible === 1 ? 'event' : 'events'}</span>
  </div>;
}
