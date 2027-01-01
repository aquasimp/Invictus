import { useEffect, useRef, useState } from 'react';
import {
  ArrowRight,
  Bell,
  CalendarDays,
  CalendarRange,
  CheckCheck,
  ChevronRight,
  ClipboardList,
  Clock3,
  Compass,
  GraduationCap,
  UserRoundSearch,
  Bookmark,
  Inbox,
  FileBadge,
  Flag,
  FolderKanban,
  House,
  LayoutDashboard,
  Medal,
  Menu,
  Moon,
  PanelLeft,
  Search,
  Settings2,
  ShieldCheck,
  Sun,
  Trophy,
  UsersRound,
  X,
  Zap,
  type LucideIcon,
} from 'lucide-react';
import type { NavItem } from './types';
import { cn } from './data';

const iconByKey: Record<string, LucideIcon> = {
  home: House,
  compass: Compass,
  learn: GraduationCap,
  people: UserRoundSearch,
  saved: Bookmark,
  inbox: Inbox,
  overview: House,
  board: Medal,
  notice: Bell,
  calendar: CalendarDays,
  settings: Settings2,
  check: CheckCheck,
  trophy: Trophy,
  teams: UsersRound,
  projects: FolderKanban,
  medal: Medal,
  schedule: CalendarRange,
  bell: Bell,
  award: FileBadge,
  admin: ShieldCheck,
  desk: LayoutDashboard,
  flag: Flag,
  shield: ShieldCheck,
  bolt: Zap,
  clock: Clock3,
  clipboard: ClipboardList,
  responses: ClipboardList,
  results: CheckCheck,
};

export function navIcon(iconKey: string): LucideIcon {
  return iconByKey[iconKey] ?? LayoutDashboard;
}

function ThemeButton() {
  const root = document.documentElement;
  const trigger = useRef<HTMLButtonElement>(null);
  const [dark, setDark] = useState(root.dataset.theme === 'dark');
  const press = useRef<number | null>(null);
  useEffect(() => {
    const sync = () => setDark(root.dataset.theme === 'dark');
    const observer = new MutationObserver(sync);
    observer.observe(root, { attributes: true, attributeFilter: ['data-theme'] });
    sync();
    return () => observer.disconnect();
  }, [root]);
  function options() {
    const menu = document.getElementById('dock-appearance');
    if (!menu || menu.matches(':popover-open')) return;
    const anchor = trigger.current!.getBoundingClientRect();
    menu.style.setProperty('--anchor-y', anchor.top + anchor.height / 2 + 'px');
    menu.showPopover();
    menu.querySelector<HTMLInputElement>('input:checked')?.focus({preventScroll:true});
  }
  const label = dark ? 'Switch to light mode' : 'Switch to dark mode';
  return <button ref={trigger} className="dock-theme" type="button" aria-label={label}
    title={label + ' · Hold for System, Light or Dark'}
    aria-description="Hold or press the up arrow for System, Light or Dark" aria-controls="dock-appearance"
    onPointerDown={e => { press.current = e.timeStamp; }}
    onPointerCancel={() => { press.current = null; }}
    onContextMenu={e => { e.preventDefault(); options(); }}
    onKeyDown={e => {
      if (e.key === 'ArrowUp' || e.key === 'ArrowDown') { e.preventDefault(); options(); }
    }}
    onClick={e => {
      // Open after release so native popover dismissal cannot swallow a long press.
      if (e.detail && press.current !== null && e.timeStamp - press.current >= 450) return options();
      document.getElementById(dark ? 'theme-light' : 'theme-dark')?.click();
    }}>
    {dark ? <Sun size={19} aria-hidden /> : <Moon size={19} aria-hidden />}
  </button>;
}

export function PhoneDock({ links }: { links: NavItem[] }) {
  return <nav className="phone-dock" aria-label="Quick navigation">
    {links.filter(link => ['/', '/explore', '/events', '/teams', '/announcements'].includes(link.href)).map(link => {
      const Icon = navIcon(link.icon);
      return <a key={link.href} href={link.href} aria-label={link.label} title={link.label}
        aria-current={link.current ? 'page' : undefined}><Icon size={19} aria-hidden /></a>;
    })}
    <ThemeButton />
  </nav>;
}

export function Navigation({ links }: { links: NavItem[] }) {
  const current = useRef<HTMLAnchorElement>(null);
  useEffect(() => {
    current.current?.scrollIntoView({ block: 'nearest' });
  }, []);
  return (
    <>
      {links.map((item, i) => {
        const Icon = navIcon(item.icon);
        const showGroup = links[i - 1]?.group !== item.group;
        return (
          <div key={item.href}>
            {showGroup && <div className="navlabel">{item.group}</div>}
            <a
              href={item.href}
              title={item.label}
              aria-label={item.label}
              className={cn('nav', item.current && 'selected')}
              ref={item.current ? current : null}
              aria-current={item.current ? 'page' : undefined}
            >
              <Icon size={18} aria-hidden />
              <span>{item.label}</span>
            </a>
          </div>
        );
      })}
      <div className="rail-theme"><ThemeButton /></div>
    </>
  );
}

/**
 * Single owner for the responsive navigation drawer, replacing static/workspace.js.
 * Supports Escape dismissal, Tab focus trapping on mobile, scrim click and focus restoration.
 */
export function setupDrawer(): () => void {
  const toggle = document.querySelector<HTMLInputElement>('#menutoggle');
  const sidebar = document.querySelector<HTMLElement>('#sidebar');
  const close = sidebar?.querySelector<HTMLButtonElement>('.drawer-close');
  const menuButton = document.querySelector<HTMLElement>('.menu');
  const scrim = document.querySelector<HTMLElement>('.scrim');
  if (!toggle || !sidebar) return () => {};

  const mobile = window.matchMedia('(max-width: 760px)');
  const setOpen = (open: boolean, moveFocus = true) => {
    toggle.checked = open;
    toggle.setAttribute('aria-expanded', String(open));
    menuButton?.setAttribute('aria-expanded', String(open));
    sidebar.dataset.open = String(open);
    if (mobile.matches) {
      document.body.classList.toggle('drawer-open', open);
    } else {
      document.body.classList.remove('drawer-open');
    }
    if (moveFocus) {
      if (open) close?.focus();
      else (menuButton ?? toggle).focus();
    }
  };

  setOpen(false, false);

  const onClose = () => setOpen(false);
  const onToggle = () => setOpen(toggle.checked);
  const onMedia = () => setOpen(false, false);
  const onScrim = (e: MouseEvent) => {
    e.preventDefault();
    setOpen(false);
  };
  const onForceClose = () => {
    if (toggle.checked) setOpen(false, false);
  };
  const onKeyDown = (event: KeyboardEvent) => {
    if (!mobile.matches || !toggle.checked) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      setOpen(false);
      return;
    }
    if (event.key !== 'Tab') return;
    const controls = sidebar.querySelectorAll<HTMLElement>('a[href], button:not([disabled])');
    if (!controls.length) return;
    const first = controls[0];
    const last = controls[controls.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  };

  close?.addEventListener('click', onClose);
  toggle.addEventListener('change', onToggle);
  scrim?.addEventListener('click', onScrim);
  mobile.addEventListener('change', onMedia);
  document.addEventListener('keydown', onKeyDown);
  document.addEventListener('invictus:close-drawer', onForceClose);

  return () => {
    document.body.classList.remove('drawer-open');
    close?.removeEventListener('click', onClose);
    toggle.removeEventListener('change', onToggle);
    scrim?.removeEventListener('click', onScrim);
    mobile.removeEventListener('change', onMedia);
    document.removeEventListener('keydown', onKeyDown);
    document.removeEventListener('invictus:close-drawer', onForceClose);
  };
}

export function MenuTriggerIcon() {
  return <Menu size={20} aria-hidden />;
}

function RailToggle() {
  const root = document.documentElement;
  const [compact, setCompact] = useState(root.dataset.rail === 'compact');
  const label = compact ? 'Expand sidebar' : 'Collapse sidebar';
  return <button type="button" className="rail-toggle" title={label} aria-label={label}
    aria-expanded={!compact} aria-controls="sidebar" onClick={() => {
      const mode = compact ? 'full' : 'compact';
      root.dataset.rail = mode;
      setCompact(!compact);
      try { localStorage.setItem('invictus-rail', mode); } catch { /* Session only. */ }
    }}>
    <PanelLeft size={18} aria-hidden />
  </button>;
}

export function PageFinder({ links }: { links: NavItem[] }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const [query, setQuery] = useState('');
  const [index, setIndex] = useState(0);
  const matches = links.filter(link =>
    `${link.label} ${link.group}`.toLowerCase().includes(query.toLowerCase().trim()),
  );

  const open = () => {
    setIndex(0);
    setQuery('');
    dialog.current?.showModal();
    input.current?.focus();
  };

  useEffect(() => {
    function shortcut(e: KeyboardEvent) {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k' && !document.querySelector('dialog[open]')) {
        e.preventDefault();
        open();
      }
    }
    document.addEventListener('keydown', shortcut);
    return () => document.removeEventListener('keydown', shortcut);
  }, []);

  useEffect(() => {
    if (dialog.current?.open) {
      document.getElementById('match-' + index)?.scrollIntoView({ block: 'nearest' });
    }
  }, [index, query]);

  return (
    <>
      <RailToggle />
      <button
        ref={trigger}
        className="find-trigger"
        type="button"
        aria-label="Search workspace"
        aria-haspopup="dialog"
        onClick={open}
      >
        <Search size={17} aria-hidden />
        <span>Search workspace</span>
        <kbd>{navigator.platform.includes('Mac') ? '⌘' : 'Ctrl'} K</kbd>
      </button>
      <dialog
        className="finder"
        ref={dialog}
        aria-label="Search workspace"
        onClick={e => {
          if (e.target === dialog.current) dialog.current.close();
        }}
        onClose={() => trigger.current?.focus()}
      >
        <div className="find-entry">
          <Search size={19} aria-hidden />
          <input
            type="search"
            role="combobox"
            aria-expanded="true"
            aria-controls="finder-list"
            aria-label="Search pages"
            aria-activedescendant={matches.length ? 'match-' + index : undefined}
            placeholder="Search pages…"
            ref={input}
            value={query}
            onChange={e => {
              setQuery(e.target.value);
              setIndex(0);
            }}
            onKeyDown={e => {
              if (!matches.length) return;
              if (e.key === 'Enter') {
                e.preventDefault();
                location.assign(matches[index].href);
              }
              if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
                e.preventDefault();
                setIndex((index + (e.key === 'ArrowUp' ? -1 : 1) + matches.length) % matches.length);
              }
            }}
          />
          <button
            type="button"
            className="secondary ui-icon-button iv-finder-close"
            aria-label="Close search"
            onClick={() => dialog.current?.close()}
          >
            <X size={16} aria-hidden />
          </button>
        </div>
        <div id="finder-list" role="listbox" aria-label="Matching pages">
          {matches.map((item, i) => {
            const Icon = navIcon(item.icon);
            return (
              <a
                key={item.href}
                id={'match-' + i}
                href={item.href}
                role="option"
                aria-selected={index === i}
                tabIndex={-1}
                onMouseEnter={() => setIndex(i)}
              >
                <span className="iv-finder-icon" aria-hidden>
                  <Icon size={17} />
                </span>
                <span className="iv-finder-label">
                  <strong>{item.label}</strong>
                  <small>{item.group}</small>
                </span>
                <ArrowRight size={15} aria-hidden />
              </a>
            );
          })}
          {!matches.length && <p role="status">No matching pages. Try a shorter search.</p>}
        </div>
      </dialog>
    </>
  );
}

export function Shortcuts({ links }: { links: NavItem[] }) {
  const priority = [
    '/admin',
    '/organiser/events',
    '/participant/events',
    '/submission',
    '/judge',
    '/teams',
    '/projects',
    '/leaderboard',
    '/events',
    '/certificates',
  ];
  const items = priority
    .map(href => links.find(link => link.href === href))
    .filter((link): link is NavItem => !!link)
    .slice(0, 4);
  return (
    <section className="panel shortcuts">
      <h2>Quick links</h2>
      {items.map(item => {
        const Icon = navIcon(item.icon);
        return (
          <a key={item.href} href={item.href}>
            <span aria-hidden>
              <Icon size={18} />
            </span>
            <span className="shortcut-title">{item.label}</span>
            <ChevronRight size={16} aria-hidden />
          </a>
        );
      })}
    </section>
  );
}
