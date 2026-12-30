import { useEffect, useState } from 'react';
import { GlassReveal } from './glass-reveal';
import { ParticleAgent, PARTICLE_AGENT_STATES, type ParticleAgentState } from './particle-agent';

export function AuthCover() {
  const [state, setState] = useState<ParticleAgentState>('idle');

  useEffect(() => {
    const panel = document.querySelector('.auth-panel');
    if (!panel) return;
    // Only focus and submission events drive the animation. Never inspect input values.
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
      panel.removeEventListener('focusin', sync);
      panel.removeEventListener('focusout', reset);
      panel.removeEventListener('submit', submit);
      panel.removeEventListener('invalid', invalid, true);
      window.removeEventListener('pageshow', sync);
    };
  }, []);

  return <>
    <ParticleAgent state={state} className="agent-stage" />
    <div className="agent-mark"><GlassReveal /></div>
    <figcaption data-pose={state} role="group" aria-label="Agent state">
      {PARTICLE_AGENT_STATES.map(item => (
        <button key={item.id} type="button" title={item.note} aria-pressed={state === item.id}
          onClick={() => setState(item.id)}>{item.label}</button>
      ))}
    </figcaption>
  </>;
}
