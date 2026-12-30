import { flushSync } from 'react-dom';
import { createRoot } from 'react-dom/client';
import './controls.css';
import { readPayload } from './app/data';
import type { CampusEventItem } from './app/types';
import { startWorkspace } from './app/workspace';

// Commit the navigation and primary view together before revealing the page.
flushSync(startWorkspace);
document.dispatchEvent(new Event('invictus:ready'));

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

const eventFilter = document.querySelector<HTMLElement>('[data-event-filter]');
if (eventFilter) {
  void import('@/components/ui/event-filter').then(({ EventFilter, readEvents }) => {
    const events = readPayload<CampusEventItem[]>('#events-payload') ?? readEvents(eventFilter);
    createRoot(eventFilter).render(<EventFilter events={events} />);
  });
}

const folders = document.querySelectorAll<HTMLElement>('[data-folder-members]');
if (folders.length) {
  void import('@/components/ui/team-folder').then(({ TeamFolder }) => {
    for (const host of folders) {
      createRoot(host).render(<TeamFolder host={host} members={Number(host.dataset.folderMembers)}
        open={host.classList.contains('is-open')} />);
    }
  });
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
