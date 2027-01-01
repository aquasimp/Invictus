import { useEffect, useRef, useState } from 'react';
import { ParticleAgent, PARTICLE_AGENT_STATES, type ParticleAgentState } from './particle-agent';

export function AuthCover() {
  const [state, setState] = useState<ParticleAgentState>('idle');
  const [open, setOpen] = useState(false);
  const toggle = useRef<HTMLButtonElement>(null);
  const controls = useRef<HTMLElement>(null);

  useEffect(() => {
    if (!open) return;
    const dismiss = (event: Event) => {
      if (!controls.current?.contains(event.target as Node)) setOpen(false);
    };
    const escape = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      setOpen(false);
      toggle.current?.focus({ preventScroll: true });
    };
    document.addEventListener('pointerdown', dismiss);
    document.addEventListener('focusin', dismiss);
    document.addEventListener('keydown', escape);
    return () => {
      document.removeEventListener('pointerdown', dismiss);
      document.removeEventListener('focusin', dismiss);
      document.removeEventListener('keydown', escape);
    };
  }, [open]);

  useEffect(() => {
    const panel = document.querySelector('.auth-panel');
    if (!panel) return;
    // React to focus and submission without inspecting input values.
    const sync = () => {
      const field = document.activeElement;
      if (!field || !panel.contains(field)) return setState('idle');
      if (field.matches('#auth-password, [type=password], .password-toggle')) setState('asleep');
      else if (field.matches('input, textarea, select')) setState('reading');
      else setState('idle');
    };
    const reset = () => setState('idle');
    const submit = () => setState('thinking');
    const invalid = () => setState('error');
    const automatic = matchMedia('(max-width:830px), (pointer:coarse) and (hover:none)');
    const resetControls = () => {
      setOpen(false);
      sync();
    };
    automatic.addEventListener('change', resetControls);
    sync();
    let timer: number | undefined;
    if (panel.querySelector('.auth-error')) {
      invalid();
      timer = window.setTimeout(sync, 1400);
    }
    panel.addEventListener('focusin', sync);
    panel.addEventListener('focusout', reset);
    panel.addEventListener('submit', submit);
    panel.addEventListener('invalid', invalid, true);
    window.addEventListener('pageshow', sync);
    return () => {
      window.clearTimeout(timer);
      automatic.removeEventListener('change', resetControls);
      panel.removeEventListener('focusin', sync);
      panel.removeEventListener('focusout', reset);
      panel.removeEventListener('submit', submit);
      panel.removeEventListener('invalid', invalid, true);
      window.removeEventListener('pageshow', sync);
    };
  }, []);

  return <>
    <ParticleAgent state={state} className="agent-stage" />
    <figcaption ref={controls} data-pose={state}>
      <button ref={toggle} type="button" className="pose-toggle" aria-expanded={open}
        aria-controls="pose-options" onClick={() => setOpen(!open)}>
        <svg width="16" height="16" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true">
          {Array.from({ length: 9 }, (_, i) =>
            <circle key={i} cx={3 + i % 3 * 5} cy={3 + Math.floor(i / 3) * 5} r="1.35" />)}
        </svg>
        Poses
      </button>
      <div id="pose-options" role="group" aria-label="Choose a pose" hidden={!open}>
        {PARTICLE_AGENT_STATES.map(item => (
          <button key={item.id} type="button" title={item.note} aria-pressed={state === item.id}
            onClick={() => {
              setState(item.id);
              setOpen(false);
              toggle.current?.focus({ preventScroll: true });
            }}>{item.label}</button>
        ))}
      </div>
    </figcaption>
  </>;
}
