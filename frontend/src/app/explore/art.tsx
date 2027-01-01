import { ArrowUpRight, Orbit } from 'lucide-react';

// A torus knot projected into the hero. Depth sorting gives the loops their over/under weave.
function strand(t: number) {
  const r = 102 + 43 * Math.cos(3 * t),
    x = r * Math.cos(2 * t),
    y = r * Math.sin(2 * t),
    z = 59 * Math.sin(3 * t);
  return [x * 0.95 + y * 0.32, y * 0.69 - x * 0.23 - z * 0.68, y * 0.64 - x * 0.22 + z * 0.74];
}
const rings = Array.from({ length: 174 }, (_, i) => {
  const t = (i * 2 * Math.PI) / 174,
    [x, y, z] = strand(t),
    [x1, y1, z1] = strand(t + 0.001);
  const angle = (Math.atan2(y1 - y, x1 - x) * 180) / Math.PI;
  const strength = (z + 160) / 320;
  return {
    x,
    y,
    z,
    angle,
    depth: Math.abs(z1 - z) / Math.hypot(x1 - x, y1 - y, z1 - z),
    colour: `color-mix(in srgb, var(--xp-thread), var(--xp-flare) ${Math.round(strength * 100)}%)`,
  };
}).sort((a, b) => a.z - b.z);

export function OrbitArt() {
  return (
    <svg aria-hidden className="xp-orbit" viewBox="-270 -165 540 330" fill="none">
      <defs>
        <radialGradient id="orb-halo">
          <stop stopColor="var(--xp-accent)" stopOpacity=".23" />
          <stop offset="1" stopColor="var(--xp-thread)" stopOpacity="0" />
        </radialGradient>
        <pattern id="orb-dots" width="15" height="15" patternUnits="userSpaceOnUse">
          <circle cx="1" cy="1" r=".8" fill="var(--xp-secondary)" opacity=".38" />
        </pattern>
      </defs>
      <ellipse rx="258" ry="185" fill="url(#orb-halo)" />
      <rect x="-245" y="-165" width="515" height="330" fill="url(#orb-dots)" />
      <g stroke="var(--xp-highlight)" strokeWidth=".7" opacity=".45">
        <ellipse rx="212" ry="86" transform="rotate(-24)" />
        <circle r="151" strokeDasharray="3 8" />
        <path d="M-236 50h20m-10-10v20M175-114h14m-7-7v14M-159-117h9m-4-4v8M200 96h16m-8-8v16" />
      </g>
      <g className="xp-knot">
        {rings.map((r, i) => (
          <ellipse
            key={i}
            cx={r.x}
            cy={r.y}
            transform={'rotate(' + r.angle + ' ' + r.x + ' ' + r.y + ')'}
            rx={Math.max(1, 34 * r.depth)}
            ry="34"
            stroke={r.colour}
            strokeWidth="1.35"
            fill="var(--xp-midnight)"
            fillOpacity=".32"
          />
        ))}
      </g>
      <path
        fill="var(--xp-highlight)"
        d="M-185 -46q3 17 16 18-13 2-16 17-2-15-16-17 14-1 16-18M164 54q2 12 12 14-10 1-12 13-2-12-12-13 10-2 12-14"
      />
      <circle cx="176" cy="-106" r="3" fill="var(--xp-flare)" />
      <circle cx="-169" cy="110" r="5" fill="var(--xp-accent)" />
    </svg>
  );
}

export function Portal() {
  return (
    <section className="xp-hero xp-portal">
      <OrbitArt />
      <div>
        <span className="xp-label">
          <Orbit size={15} /> Invictus Explore
        </span>
        <h2>Find your next move.</h2>
        <p>Meet teammates, take on challenges and apply for jobs or internships.</p>
        <div className="xp-row">
          <a className="xp-accent" href="/explore">
            Explore opportunities <ArrowUpRight size={17} />
          </a>
          <a className="xp-light" href="/explore/learn">
            Learn & practice
          </a>
        </div>
      </div>
    </section>
  );
}

export function Pattern({ seed }: { seed: string }) {
  const n = Array.from(seed).reduce((a, c) => a + c.charCodeAt(0), 0);
  const shape = n % 5;
  return (
    <svg
      aria-hidden
      className="xp-pattern"
      viewBox="0 0 200 104"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.2"
    >
      {Array.from({ length: 23 }, (_, i) => {
        switch (shape) {
          case 0:
            return (
              <ellipse
                key={i}
                cx={72 + i * 3}
                cy="52"
                rx="59"
                ry="26"
                transform={'rotate(' + i * 7 + ' 115 52)'}
              />
            );
          case 1:
            return (
              <path
                key={i}
                transform={'translate(' + i * 4 + ' ' + (i % 2) + ')'}
                d="M-35 116Q-10 0 38 48T100 10L118-15"
              />
            );
          case 2:
            return (
              <rect
                key={i}
                x="66"
                y="8"
                width="87"
                height="88"
                rx="10"
                transform={'rotate(' + i * 4 + ' 110 52) scale(' + (1 - i * 0.018) + ')'}
              />
            );
          case 3:
            return (
              <circle
                key={i}
                cx={114 + Math.cos(i / 5) * i * 1.9}
                cy={55 + Math.sin(i / 5) * i * 1.8}
                r={6 + i * 3}
              />
            );
          default:
            return (
              <path
                key={i}
                d="M-5 110 65 0l45 77 46-60 60 102"
                transform={'translate(' + (i * 2 - 7) + ' ' + (i * 3 - 34) + ')'}
              />
            );
        }
      })}
    </svg>
  );
}
