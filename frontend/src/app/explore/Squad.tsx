import { useState } from 'react';
import { ArrowUpRight, UsersRound } from 'lucide-react';
import { common, personUrl, skills, tags, type Board, type Profile } from './model';
import { Pills } from './shared';

// Each bit represents a requested skill. Keep only the smallest group for every reachable set.
// A snapshot per person prevents a single member from filling multiple seats.
export function suggest(data: Board, people: Profile[], wanted: string[], capacity: number) {
  const mask = (p?: Profile) =>
    common(wanted, skills(data, p)).reduce((m, s) => m | (1 << wanted.indexOf(s)), 0);
  const mine = mask(data.profile);
  const options = new Map<number, Profile[]>([[mine, []]]);
  const used = new Set<number>();
  for (const p of people) {
    const extra = mask(p) & ~mine;
    if (!extra || used.has(extra)) continue;
    used.add(extra);
    for (const [m, team] of Array.from(options)) {
      if (team.length >= capacity) continue;
      const next = m | extra,
        current = options.get(next);
      if (!current || current.length > team.length + 1) options.set(next, [...team, p]);
    }
  }
  const covered = (m: number) => wanted.filter((_, i) => m & (1 << i));
  const [best, group] = Array.from(options).sort(
    ([a, x], [b, y]) => covered(b).length - covered(a).length || x.length - y.length,
  )[0];
  return { group, covered: covered(best), own: covered(mine) };
}

export function Squad({ data, people, needs }: { data: Board; people: Profile[]; needs: string }) {
  const [seats, set] = useState(2);
  const wanted = tags(needs).filter(
    (s, i, list) => list.findIndex((t) => t.toLowerCase() === s.toLowerCase()) === i,
  );
  if (!wanted.length) return null;
  if (wanted.length > 10) return <p>Choose up to 10 priority skills to build a team suggestion.</p>;
  const { group, covered, own } = suggest(data, people, wanted, seats);
  return (
    <section className="xp-box xp-squad">
      <div className="xp-row xp-between">
        <h2>
          <UsersRound size={22} /> Team builder
        </h2>
        <label className="xp-row">
          Open seats
          <select value={seats} onChange={(e) => set(Number(e.target.value))}>
            {[1, 2, 3, 4, 5].map((n) => (
              <option key={n}>{n}</option>
            ))}
          </select>
        </label>
      </div>
      <div className="xp-row xp-between">
        <div>
          <h3>
            {covered.length} of {wanted.length} skills covered
          </h3>
          <p>
            {own.length} from you · {covered.length - own.length} from {group.length} suggested{' '}
            {group.length === 1 ? 'teammate' : 'teammates'}
          </p>
        </div>
        <Pills value={wanted.join(', ')} highlights={covered} />
      </div>
      <div className="xp-coverage">
        {wanted.map((s) => (
          <span key={s} data-hit={covered.includes(s)} data-own={own.includes(s)} />
        ))}
      </div>
      {group.map((p) => (
        <div className="xp-row xp-between" key={p.id}>
          <a href={personUrl(p.id)} className="xp-link">
            {p.name} <ArrowUpRight size={15} />
          </a>
          <strong>
            {common(wanted, skills(data, p))
              .filter((s) => !own.includes(s))
              .join(', ')}
          </strong>
        </div>
      ))}
      {covered.length < wanted.length && (
        <p>Still needed · {wanted.filter((s) => !covered.includes(s)).join(', ')}</p>
      )}
      <p>
        Uses matching skill tags and practice badges from the filtered profiles. It maximises coverage with the
        fewest seats. Open a profile to invite someone.
      </p>
    </section>
  );
}
