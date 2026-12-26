import { createRoot } from 'react-dom/client';
import { ConfirmDialog } from '@/components/primitives';

/**
 * Replaces raw <details class="delete-zone"> disclosures with accessible native
 * <dialog> confirmation modals while preserving server POST action, CSRF and exact-name checks.
 */
export function enhanceDeleteZones() {
  const zones = document.querySelectorAll<HTMLDetailsElement>('details.delete-zone');
  for (const details of zones) {
    const summary = details.querySelector('summary');
    const form = details.querySelector<HTMLFormElement>('form[method="post"]');
    if (!summary || !form) continue;
    const action = form.getAttribute('action');
    const csrf = form.querySelector<HTMLInputElement>('input[name="_csrf"]')?.value ?? '';
    const desc = form.querySelector('p')?.textContent?.trim() ?? 'This action cannot be undone.';
    const confirmInput = form.querySelector<HTMLInputElement>('input[name="confirmation"]');
    const expectedText = confirmInput?.placeholder?.trim() || undefined;
    const inputLabel = confirmInput?.closest('label')?.firstChild?.textContent?.trim() || undefined;
    const submitBtn = form.querySelector<HTMLButtonElement>('button');
    const triggerLabel = summary.textContent?.trim() ?? 'Delete';
    const confirmLabel = submitBtn?.textContent?.trim() ?? 'Delete permanently';

    const host = document.createElement('div');
    host.className = 'iv-delete-modal-host';
    details.replaceWith(host);
    if (!action) continue;

    createRoot(host).render(
      <ConfirmDialog
        triggerLabel={triggerLabel}
        title={triggerLabel}
        description={desc}
        action={action}
        csrf={csrf}
        confirmLabel={confirmLabel}
        expectedText={expectedText}
        inputLabel={inputLabel}
        tone="danger"
      />,
    );
  }
}

/**
 * Adds crisp client-side search & role filter chips inside Admin -> Manage access.
 */
export function enhanceAdminAccounts() {
  const panel = document.querySelector<HTMLElement>('[data-admin-accounts]');
  if (!panel) return;
  const items = Array.from(panel.querySelectorAll<HTMLDetailsElement>('details.notice'));
  if (items.length < 2) return;
  const header = panel.querySelector('.searchbar');
  if (!header) return;
  const bar = document.createElement('div');
  bar.className = 'iv-role-filter';
  const roles = ['All', 'Organiser', 'Judge', 'Participant'];
  let active = 'All';
  const buttons: HTMLButtonElement[] = [];

  const apply = () => {
    for (const item of items) {
      const role = item.querySelector('.pill')?.textContent?.trim() ?? '';
      item.hidden = active !== 'All' && role !== active;
    }
    buttons.forEach(btn => btn.setAttribute('aria-pressed', String(btn.dataset.role === active)));
  };

  for (const role of roles) {
    const count =
      role === 'All'
        ? items.length
        : items.filter(i => i.querySelector('.pill')?.textContent?.trim() === role).length;
    if (role !== 'All' && count === 0) continue;
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'event-filter-chip';
    btn.dataset.role = role;
    btn.textContent = `${role} (${count})`;
    btn.setAttribute('aria-pressed', String(role === active));
    btn.addEventListener('click', () => {
      active = role;
      apply();
    });
    buttons.push(btn);
    bar.append(btn);
  }
  header.after(bar);
}
