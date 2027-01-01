import { useState } from 'react';

export function GlassReveal() {
  const [revealing, setRevealing] = useState(true);
  return (
    <div
      className={revealing ? 'glass-reveal is-revealing' : 'glass-reveal'}
      aria-hidden="true"
      onPointerEnter={event => {
        if (event.pointerType !== 'touch') setRevealing(true);
      }}
      onAnimationEnd={event => {
        if (event.animationName === 'mark-reveal') setRevealing(false);
      }}
    >
      <span className="glass-reveal__lens" />
      <span className="glass-reveal__mark" />
    </div>
  );
}
