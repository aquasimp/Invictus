import { useEffect, useLayoutEffect, useState } from 'react';
import { AlarmClock, Plus } from 'lucide-react';
import { exploreRequest, fields, type Context } from './model';

export function ExamEditor({ count, set }: { count: number; set: (n: number) => void }) {
  return (
    <div className="xp-stack">
      <label className="xp-check">
        <input type="checkbox" checked={!!count} onChange={(e) => set(e.target.checked ? 1 : 0)} />
        Require a timed assessment
      </label>
      {!!count && (
        <>
          <p>One attempt before applying. Participants see the questions only after starting. </p>
          <label className="xp-check">
            <input type="checkbox" name="monitored" />
            Require browser proctoring with participant consent
          </label>
          <small>
            Tab exits, paste counts and connection gaps for human review only. No camera or clipboard contents.
          </small>
          <div className="xp-fields">
            <label>
              Minutes
              <input type="number" name="minutes" min={1} max={60} defaultValue={10} required />
            </label>
            <label>
              Pass mark out of {count}
              <input type="number" name="passMark" min={1} max={count} defaultValue={1} required />
            </label>
          </div>
          {Array.from({ length: count }, (_, i) => (
            <fieldset className="xp-stack xp-result" key={i}>
              <label>
                Question {i + 1}
                <textarea name={'prompt' + i} maxLength={500} required />
              </label>
              {['A', 'B', 'C'].map((letter, j) => (
                <label key={j}>
                  Option {letter}
                  <input name={'option' + i + '-' + j} maxLength={180} required />
                </label>
              ))}
              <label>
                Correct answer
                <select name={'answer' + i}>
                  {['A', 'B', 'C'].map((l, j) => (
                    <option value={j} key={l}>
                      {l}
                    </option>
                  ))}
                </select>
              </label>
            </fieldset>
          ))}
          <div className="xp-row">
            {count < 12 && (
              <button type="button" className="alt" onClick={() => set(count + 1)}>
                <Plus size={15} />
                Add question
              </button>
            )}
            <button type="button" className="alt" onClick={() => set(count - 1)}>
              Remove last
            </button>
          </div>
        </>
      )}
    </div>
  );
}
export function collectExam(count: number, f: Record<string, string>) {
  if (!count) return null;
  return {
    monitored: !!f.monitored,
    minutes: Number(f.minutes),
    passMark: Number(f.passMark),
    questions: Array.from({ length: count }, (_, i) => ({
      prompt: f['prompt' + i],
      options: [0, 1, 2].map((j) => f['option' + i + '-' + j]),
      correct: Number(f['answer' + i]),
    })),
  };
}

export function Exam({ ctx, listing }: { ctx: Context; listing: number }) {
  const s = ctx.data.exam!;
  const remaining = () => Math.max(0, Math.ceil(((s.expires ?? 0) - s.serverTime - performance.now()) / 1000));
  const [left, update] = useState(remaining);
  const [consent, agree] = useState(false);
  const active = s.monitored && !!s.expires && s.score === null && left > 0;
  // Attach before the first question is painted, including on a resumed attempt.
  useLayoutEffect(() => {
    if (!active) return;
    const signal = (kind: string) => {
      void exploreRequest('/explore/signal', {
        method: 'POST',
        headers: { 'X-CSRF-Token': ctx.shell.csrf },
        body: new URLSearchParams({ listing: String(listing), kind }),
        keepalive: true,
      }).catch(() => {});
    };
    const visibility = () => {
      if (document.hidden) signal('hidden');
    };
    const paste = () => signal('paste');
    document.addEventListener('visibilitychange', visibility);
    document.addEventListener('paste', paste);
    const timer = setInterval(() => signal('heartbeat'), 15000);
    return () => {
      document.removeEventListener('visibilitychange', visibility);
      document.removeEventListener('paste', paste);
      clearInterval(timer);
    };
  }, [active, listing, ctx.shell.csrf]);
  useEffect(() => {
    if (!s.expires || s.score !== null) return;
    const timer = setInterval(() => update(remaining()), 500);
    return () => clearInterval(timer);
  }, [s]);
  if (s.score !== null)
    return (
      <div className="xp-result">
        Score {s.score}/{s.count} ·{' '}
        {s.score >= s.passMark ? 'Passed' : 'Below the pass mark. No attempts remaining.'}
      </div>
    );
  if (!s.expires)
    return (
      <div className="xp-stack">
        <h3>
          <AlarmClock size={18} /> Timed assessment
        </h3>
        <p>
          Answer {s.count} questions in {s.minutes} min. Score at least {s.passMark}/{s.count} to continue. The
          listing deadline also applies.
        </p>
        <p>One attempt. The clock continues if you leave. Submit all answers before time runs out.</p>
        {s.monitored && (
          <>
            <p>
              Browser proctoring records tab exits, paste counts and connection gaps over 45 seconds during the
              test. The host reviews these counts. No camera, audio or clipboard content is collected. These
              signals do not affect your score.
            </p>
            <label className="xp-check">
              <input type="checkbox" checked={consent} onChange={(e) => agree(e.target.checked)} />I consent to
              browser proctoring for this attempt.
            </label>
          </>
        )}
        <button
          disabled={ctx.busy || (s.monitored && !consent)}
          onClick={() => {
            if (confirm('Start your only timed attempt now?')) ctx.act('start', { listing, consent });
          }}
        >
          Start timed assessment
        </button>
      </div>
    );
  if (!left) return <div className="xp-result">Time expired. No attempts remaining.</div>;
  return (
    <form
      className="xp-form"
      onSubmit={(e) => {
        e.preventDefault();
        const f = fields(e.currentTarget);
        const choices = s.questions.map((_, i) => f['q' + i]).join(',');
        if (confirm('Submit final answers? You cannot retake this assessment.'))
          ctx.act('finish', { listing, choices });
      }}
    >
      <h3 role="timer">
        <AlarmClock size={18} /> {Math.floor(left / 60)}:{String(left % 60).padStart(2, '0')} remaining
      </h3>
      {s.monitored && <small>Browser proctoring active · Tab exits, paste counts and connection gaps</small>}
      {s.questions.map((q, i) => (
        <fieldset key={i}>
          <legend>
            {i + 1}. {q.prompt}
          </legend>
          {q.options.map((v, j) => (
            <label key={j} className="xp-option">
              <input type="radio" required name={'q' + i} value={j} />
              {v}
            </label>
          ))}
        </fieldset>
      ))}
      <button disabled={ctx.busy}>Submit final answers</button>
    </form>
  );
}
