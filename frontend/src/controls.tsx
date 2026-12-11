import { createRoot } from 'react-dom/client';
import './controls.css';

function mountPoint(parent: HTMLElement, after?: HTMLElement) {
  const host = document.createElement('div');
  host.className = 'react-control';
  if (after) after.after(host);
  else parent.append(host);
  return createRoot(host);
}

const selectorFields = document.querySelectorAll<HTMLInputElement | HTMLSelectElement>('[data-selector] select, [data-selector] input[list]');
if (selectorFields.length) {
  void import('@/components/ui/astryx-selector-option').then(({ AstryxSelector }) => {
    document.documentElement.dataset.astryxTheme = 'neutral';
    for (const field of selectorFields) {
      mountPoint(field.parentElement!, field.previousElementSibling as HTMLElement).render(<AstryxSelector field={field} />);
    }
  });
}

const dateFields = document.querySelectorAll<HTMLInputElement>('[data-date-wheel] input[data-min-date]');
if (dateFields.length && typeof HTMLDialogElement.prototype.showModal === 'function') {
  void import('@/components/ui/date-wheel-picker').then(({ DateWheelField }) => {
    for (const input of dateFields) {
      mountPoint(input.parentElement!).render(<DateWheelField input={input} min={input.dataset.minDate!} />);
    }
  });
}

const teammateFields = document.querySelectorAll<HTMLSelectElement>('[data-teammate-count] select');
if (teammateFields.length) {
  void import('@/components/ui/guest-selector').then(({ TeammateSelector }) => {
    for (const field of teammateFields) mountPoint(field.parentElement!).render(<TeammateSelector field={field} />);
  });
}

for (const section of document.querySelectorAll<HTMLElement>('[data-team-registration]')) {
  const teammates = section.querySelector<HTMLSelectElement>('[name=teammates]')!;
  const team = section.querySelector<HTMLSelectElement>('[name=team]');
  const newTeam = section.querySelector<HTMLElement>('[data-new-team]')!;
  const details = section.querySelector<HTMLElement>('[data-team-details]')!;
  const fields = details.querySelectorAll<HTMLInputElement | HTMLSelectElement>('[name=teamName], [name=track]');
  function syncTeamFields() {
    newTeam.hidden = !!team?.value;
    details.hidden = Number(teammates.value) === 0;
    const active = !newTeam.hidden && !details.hidden;
    for (const field of fields) field.required = active;
    section.dispatchEvent(new CustomEvent('invictus:team-toggle', { bubbles: true, detail: { active } }));
  }
  section.addEventListener('input', syncTeamFields);
  section.addEventListener('change', syncTeamFields);
  syncTeamFields();
}

const eventFilter = document.querySelector<HTMLElement>('[data-event-filter]');
if (eventFilter) {
  const cards = [...document.querySelectorAll<HTMLElement>('[data-event-category]')];
  const categories = [...new Set(cards.map(card => card.dataset.eventCategory!))].sort((a, b) => a.localeCompare(b));
  if (categories.length > 1) {
    void import('@/components/ui/event-filter').then(({ EventFilter }) => {
      createRoot(eventFilter).render(<EventFilter cards={cards} categories={categories} />);
    });
  }
}

const roster = document.querySelector<HTMLElement>('[data-team-roster]');
if (roster) {
  void import('@/components/ui/team-roster').then(({ TeamRoster }) => {
    createRoot(roster).render(<TeamRoster members={Number(roster.dataset.members)}
      capacity={Number(roster.dataset.capacity)} canShare={roster.dataset.share === 'true'} />);
  });
}

const formBuilders = document.querySelectorAll<HTMLElement>('[data-form-builder]');
if (formBuilders.length) {
  void import('@/components/ui/form-builder').then(({ FormBuilder }) => {
    for (const host of formBuilders) {
      const schemaSelector = host.dataset.schemaInput!;
      const schemaInput = document.querySelector<HTMLInputElement>(schemaSelector);
      const presetsSelector = host.dataset.presetsInput;
      const presetsInput = presetsSelector ? document.querySelector<HTMLInputElement>(presetsSelector) : null;
      if (schemaInput) {
        createRoot(host).render(
          <FormBuilder
            schemaInput={schemaInput}
            presetsJson={presetsInput?.value ?? '{}'}
            defaultPreset={host.dataset.defaultPreset}
            legacyQuestionSelector={host.dataset.legacyQuestion}
          />,
        );
      }
    }
  });
}
