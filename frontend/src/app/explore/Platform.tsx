import { useState, useEffect } from 'react';
import {
  ArrowUpRight,
  Bot,
  Check,
  CodeXml,
  Play,
  LockKeyhole,
  Radio,
  ArrowRight,
  RotateCw,
  Trash2,
} from 'lucide-react';
import { fields, stamp, itemUrl, tour, type Context, type Session } from './model';
import { Back, Heading, Empty, Join } from './shared';

type Props = { ctx: Context };
export function PracticeLinks({ ctx: { data } }: Props) {
  return (
    <div className="xp-workbenches">
      <a href="/explore/interview">
        <Bot />
        <span>
          <strong>{tour ? 'Interview practice' : 'AI interviews'}</strong>
          <small>Three questions with feedback after each answer</small>
        </span>
        <ArrowUpRight />
      </a>
      <a href="/explore/code">
        <CodeXml />
        <span>
          <strong>Code lab</strong>
          <small>
            JavaScript · {data.solutions?.filter((s) => s.solved).length || 0} of {data.tasks.length} challenges
            passed
          </small>
        </span>
        <ArrowUpRight />
      </a>
    </div>
  );
}
function Member({ ctx }: Props) {
  return ctx.shell.user ? (
    <Empty>Switch to a participant account to practise.</Empty>
  ) : (
    <Join title="Sign in to start practising" />
  );
}
type Verdict = {
  examples: { actual: number | null; error: string; passed: boolean }[];
  hiddenPassed: number;
  hiddenCount: number;
  accepted: boolean;
};
export function CodeLab({ ctx }: Props) {
  const { data, busy } = ctx;
  const task = data.tasks.find((t) => t.key === data.key) || data.tasks[0];
  const saved = data.solutions?.find((s) => s.key === task.key);
  const [code, edit] = useState(saved?.source || 'function solve(input) {\n  // Return an integer\n  \n}');
  const [result, set] = useState<(Verdict & { submitted: boolean }) | null>(null);
  const [running, run] = useState(false);
  const [input, setInput] = useState('');
  const [output, setOutput] = useState('');
  async function trial() {
    run(true);
    setOutput('');
    try {
      const r = await ctx.post<{ actual: number | null; error: string }>('trial', { source: code, input });
      setOutput(r.error || 'Returned ' + r.actual);
    } catch {
      /* The request helper reports errors. */
    } finally {
      run(false);
    }
  }
  async function execute(submit: boolean) {
    run(true);
    set(null);
    try {
      const r = await ctx.post<Verdict>('run', { task: task.key, source: code, submit });
      set({ ...r, submitted: submit });
    } catch {
      /* Explore presents the server error. */
    } finally {
      run(false);
    }
  }
  const related = data.listings.filter((l) => l.codingTask === task.key && !l.closed && l.closesAt > data.now);
  return (
    <>
      <Back href="/explore/learn" label="Learn & practice" />
      <Heading
        title="Code lab"
        sub="Run examples, then submit against hidden cases to qualify for matching openings."
      />
      <div className="xp-categories xp-problems">
        {data.tasks.map((t) => (
          <a key={t.key} href={'/explore/code/' + t.key} aria-current={t === task ? 'page' : undefined}>
            {data.solutions?.some((s) => s.key === t.key && s.solved) && <Check size={16} />}
            {t.title}
          </a>
        ))}
      </div>
      <div className="xp-split xp-lab">
        <section className="xp-box">
          <span className="xp-label">
            {saved?.solved || result?.accepted ? 'Passed' : 'Challenge ' + (data.tasks.indexOf(task) + 1)}
          </span>
          <h2>{task.title}</h2>
          <p>{task.prompt}</p>
          <small>
            Implement solve(input) with an integer array as input. Return a single integer. Each test runs in a
            fresh JavaScript environment.
          </small>
          {task.examples.map((e, i) => {
            const output = result?.examples[i];
            return (
              <div className="xp-case" key={i}>
                <div className="xp-row xp-between">
                  <small>Example {i + 1}</small>
                  {output && <strong>{output.passed ? '✓ Passed' : 'Failed'}</strong>}
                </div>
                <code>
                  solve({JSON.stringify(e.input)}) → {e.expected}
                </code>
                {output && !output.passed && <p>{output.error || 'Returned ' + output.actual}</p>}
              </div>
            );
          })}
          <div aria-live="polite">
            {result?.submitted && (
              <div className="xp-result">
                <strong>
                  {result.accepted ? 'Challenge passed' : 'Try again'} · {result.hiddenPassed}/
                  {result.hiddenCount} hidden cases
                </strong>
                <p>
                  {result.accepted
                    ? 'You can use this result on applications.'
                    : saved?.solved
                      ? 'Your previous pass still counts.'
                      : 'Check your solution on boundary cases.'}
                </p>
              </div>
            )}
          </div>
          {related.map((l) => (
            <a className="xp-link" key={l.id} href={itemUrl('job-' + l.id)}>
              {l.title} <ArrowRight size={15} />
            </a>
          ))}
        </section>
        {data.profile ? (
          <section className="xp-editor">
            <div className="xp-row xp-between">
              <strong>
                <CodeXml size={19} /> solution.js
              </strong>
              <small>QuickJS · 8 MB</small>
            </div>
            <textarea
              aria-label="JavaScript solution"
              spellCheck={false}
              autoComplete="off"
              autoCapitalize="off"
              maxLength={12000}
              value={code}
              onChange={(e) => {
                edit(e.target.value);
                setOutput('');
                set(null);
              }}
              readOnly={running}
            />
            <details>
              <summary>Try custom input</summary>
              <div className="xp-stack">
                <label>
                  Integers separated by commas
                  <input
                    aria-label="Custom input"
                    value={input}
                    disabled={running}
                    onChange={(e) => {
                      setInput(e.target.value);
                      setOutput('');
                    }}
                    maxLength={1500}
                    placeholder="4, -2, 3"
                  />
                </label>
                <div className="xp-row">
                  <button className="alt" disabled={busy} onClick={trial}>
                    Run custom case
                  </button>
                  <output aria-live="polite">{output}</output>
                </div>
              </div>
            </details>
            <small>Submit to save. A failed attempt keeps your last passing solution.</small>
            <div className="xp-row xp-between">
              <button className="alt" disabled={busy} onClick={() => execute(false)}>
                <Play size={15} />
                Run examples
              </button>
              <button disabled={busy} onClick={() => execute(true)}>
                {running ? 'Testing…' : 'Submit solution'}
                <ArrowRight size={16} />
              </button>
            </div>
          </section>
        ) : (
          <section className="xp-box">
            <Member ctx={ctx} />
          </section>
        )}
      </div>
    </>
  );
}

function History({ session }: { session: Session }) {
  return (
    <>
      {session.turns
        .filter((t) => t.answer)
        .map((t) => (
          <article className="xp-box" key={t.number}>
            <span className="xp-label">Question {t.number}</span>
            <h3>{t.question}</h3>
            <p className="xp-prose">{t.answer}</p>
            {t.feedback && (
              <div className="xp-coaching">
                <strong>
                  <Bot size={19} /> Coach feedback
                </strong>
                <p>{t.feedback}</p>
              </div>
            )}
          </article>
        ))}
    </>
  );
}

function Provider({ ctx: { data } }: Props) {
  if (tour) return <small>Demo feedback uses a checklist in this tab. Avoid personal details.</small>;
  return (
    <small>
      <LockKeyhole size={14} />{' '}
      {data.coach ? (
        <>
          <b>{data.coach}</b> processes your role, question and answer. Avoid personal or confidential details.
          AI feedback can be wrong.
        </>
      ) : (
        'The interview model is offline. Ask the host to connect a model to continue.'
      )}
    </small>
  );
}
function Room({ ctx, session: s }: Props & { session: Session }) {
  const question = s.turns.find((t) => !t.answer);
  const [answer, set] = useState('');
  const manage = (action: string) =>
    ctx.act('interview/manage', { id: s.id, action }, action === 'Delete' ? '/explore/interview' : undefined);
  return (
    <>
      <Back href="/explore/interview" label="My interviews" />
      <Heading
        title={s.topic}
        sub={
          (s.shared
            ? 'Answers shared with host'
            : s.application
              ? 'Private · Invited interview'
              : 'Private practice') +
          ' · ' +
          stamp(s.started)
        }
      />
      <div className="xp-rounds">
        {[1, 2, 3].map((i) => (
          <span key={i} data-active={i <= (question?.number || 3)}>
            {['Experience', 'Decisions', 'Impact'][i - 1]}
          </span>
        ))}
      </div>
      {question ? (
        <form
          className="xp-box xp-form"
          onSubmit={(e) => {
            e.preventDefault();
            ctx.act('interview/answer', { id: s.id, number: question.number, answer });
          }}
        >
          <span className="xp-label">
            <Bot size={17} />
            Question {question.number} of 3
          </span>
          <h2>{question.question}</h2>
          <textarea
            aria-label="Your answer"
            required
            maxLength={2000}
            rows={6}
            value={answer}
            readOnly={ctx.busy}
            onChange={(e) => set(e.target.value)}
            placeholder="Describe what you did and what changed…"
          />
          <div className="xp-row xp-between">
            <small>{answer.length} / 2000</small>
            <button disabled={ctx.busy || !answer.trim() || !ctx.data.coach}>
              {ctx.busy ? 'Reviewing your answer…' : 'Submit answer'} <ArrowRight size={16} />
            </button>
          </div>
          <Provider ctx={ctx} />
        </form>
      ) : (
        <section className="xp-box">
          <h2>Interview complete</h2>
          <p>Review your three answers and private feedback below.</p>
          {s.application && (
            <>
              <p>
                Share all three questions and your answers with the hiring team. Your feedback stays private.
                Revoking access cannot recall copies they saved.
              </p>
              <button disabled={ctx.busy} onClick={() => manage(s.shared ? 'Unshare' : 'Share')}>
                {s.shared ? 'Revoke access' : 'Share answers with host'}
              </button>
            </>
          )}
        </section>
      )}
      <History session={s} />
      <div className="xp-row xp-between">
        <a className="xp-link" href="/explore/interview">
          All interviews
        </a>
        <button
          className="alt"
          disabled={ctx.busy}
          onClick={() => {
            if (confirm('Delete this interview and remove access for anyone you shared it with?'))
              manage('Delete');
          }}
        >
          <Trash2 size={16} /> Delete interview
        </button>
      </div>
    </>
  );
}

export function Interviews({ ctx }: Props) {
  const { data } = ctx;
  if (!data.profile) return <Member ctx={ctx} />;
  if (data.key) {
    const s = data.interviews?.find((s) => String(s.id) === data.key);
    return s ? (
      <Room ctx={ctx} session={s} />
    ) : (
      <Empty>
        Interview unavailable. <a href="/explore/interview">View my interviews</a>
      </Empty>
    );
  }
  const listing = data.listings.find(
    (l) => String(l.id) === new URLSearchParams(location.search).get('listing'),
  );
  const invited =
    listing && data.applications?.some((a) => a.listing === listing.id && a.stage === 'Interview');
  return (
    <>
      <Back href="/explore/learn" label="Learn & practice" />
      <Heading
        title={tour ? 'Interview practice' : 'AI interviews'}
        sub="Rehearse a real project story. Your coach follows up on the details and gives feedback as you go."
      />
      <div className="xp-split">
        <form
          className="xp-box xp-form"
          onSubmit={(e) => {
            e.preventDefault();
            ctx.act('interview/start', listing ? { listing: listing.id } : fields(e.currentTarget));
          }}
        >
          <div className="xp-coach-art">
            <Bot size={44} />
            <span>{invited ? 'Invited interview' : 'Private practice'}</span>
          </div>
          {listing ? (
            <>
              <h2>{listing.title}</h2>
              <p>{listing.company}</p>
            </>
          ) : (
            <label>
              Role or skill
              <input name="topic" maxLength={120} required placeholder="e.g. Frontend engineer" />
            </label>
          )}
          <p>
            Three written questions.{' '}
            {invited ? 'You choose whether to share the finished answers.' : 'Only you can see this session.'}
          </p>
          <Provider ctx={ctx} />
          <button disabled={ctx.busy || !data.coach}>
            Start interview <ArrowRight size={16} />
          </button>
        </form>
        <section className="xp-stack">
          <h2>
            Your interviews <small>{data.interviews?.length || 0} / 20</small>
          </h2>
          {data.interviews?.length ? (
            data.interviews.map((s) => (
              <a key={s.id} className="xp-box" href={'/explore/interview/' + s.id}>
                <small>
                  {stamp(s.started)} · {s.shared ? 'Shared' : s.application ? 'Invited' : 'Private'}
                </small>
                <div className="xp-row xp-between">
                  <h3>{s.topic}</h3>
                  <ArrowUpRight size={17} />
                </div>
                <p>
                  {s.turns.some((t) => !t.answer) ? 'Resume question ' + s.turns.length : 'Review feedback'}
                </p>
              </a>
            ))
          ) : (
            <Empty>Start your first interview here. You can pause between questions and come back later.</Empty>
          )}
        </section>
      </div>
    </>
  );
}

export function CandidateReview({
  ctx,
  listing,
  application,
}: Props & { listing: number; application: number }) {
  const r = ctx.data.reports?.find((r) => r.application === application);
  return (
    <>
      {ctx.data.interviews
        ?.filter((s) => s.application === application)
        .map((s) => (
          <details key={s.id}>
            <summary>Shared interview · {stamp(s.started)}</summary>
            <History session={s} />
          </details>
        ))}
      {r && (
        <details>
          <summary>Proctoring report · {r.reviewed ? 'Reviewed' : 'Awaiting review'}</summary>
          <form
            className="xp-stack xp-form"
            onSubmit={(e) => {
              e.preventDefault();
              ctx.act('review-signal', { listing, application, ...fields(e.currentTarget) });
            }}
          >
            <small>Consent recorded {stamp(r.consent)} IST</small>
            <strong>
              {r.interruptions} tab exits · {r.pastes} pastes · {r.gaps} connection gaps
            </strong>
            <p>
              Browser signals may be missing or caused by interruptions and accessibility tools. Ask the
              participant for context before deciding.
            </p>
            <label>
              Internal review note
              <textarea name="note" maxLength={400} defaultValue={r.note} required />
            </label>
            <button className="alt" disabled={ctx.busy}>
              Save review
            </button>
          </form>
        </details>
      )}
    </>
  );
}

export function Ledger({ ctx }: Props) {
  if (!ctx.data.receipts?.length) return null;
  return (
    <section className="xp-box">
      <h2>Payments & refunds</h2>
      {ctx.data.receipts.map((r) => (
        <div className="xp-row xp-between" key={r.reference}>
          <div>
            <a className="xp-link" href={itemUrl('job-' + r.listing)}>
              {ctx.data.listings.find((l) => l.id === r.listing)?.title}
            </a>
            <p>
              ₹{r.paise / 100} · {r.provider} · {stamp(r.updated)}
            </p>
            <small>{r.reference}</small>
          </div>
          <span className="xp-status">{r.state}</span>
          {ctx.data.profile && r.state === 'Refund pending' && (
            <button
              className="alt"
              disabled={ctx.busy}
              onClick={() => ctx.act('checkout', { reference: r.reference, action: 'Refresh' })}
            >
              Check refund
            </button>
          )}
        </div>
      ))}
    </section>
  );
}
export function Pending({ ctx, listing }: Props & { listing: number }) {
  const r = ctx.data.receipts?.find((r) => r.listing === listing && r.state === 'Pending');
  const action = (action: string) => {
    if (r) ctx.act('checkout', { reference: r.reference, action }, location.pathname);
  };
  const returned = new URLSearchParams(location.search).has('checkout');
  useEffect(() => {
    if (returned && r) action('Refresh');
  }, []);
  if (!r) return null;
  return (
    <>
      <p>
        ₹{r.paise / 100} · {r.provider} · Seat held until {stamp(r.expires)} IST. Your session link unlocks
        after payment verification.
      </p>
      <div className="xp-row">
        <button disabled={ctx.busy || r.expires <= ctx.data.now} onClick={() => action('Resume')}>
          Resume checkout
        </button>
        <button disabled={ctx.busy} className="alt" onClick={() => action('Refresh')}>
          Check payment
        </button>
        <button
          disabled={ctx.busy}
          className="alt"
          onClick={() => {
            if (confirm('Cancel this unpaid checkout?')) action('Release');
          }}
        >
          Release seat
        </button>
      </div>
    </>
  );
}

export function Integrations({ ctx }: Props) {
  const c = ctx.data.integrations;
  if (!c) return <Empty>Only administrators can access integration settings and delivery logs.</Empty>;
  return (
    <>
      <Back href="/explore/studio" label="Host studio" />
      <Heading
        title="Integrations"
        sub="Listing and application updates include IDs and stages. Answers and contact details stay in Invictus."
      >
        <button className="alt" onClick={() => location.reload()}>
          <RotateCw size={15} /> Refresh
        </button>
      </Heading>
      {ctx.data.checkoutMode === 'Demo' && (
        <p>Local preview · Payments and notifications go to test receivers on this computer.</p>
      )}
      <div className="xp-grid">
        {[
          ['ATS webhook', c.ats, 'Signed JSON events'],
          ['Slack', c.slack, 'Incoming webhook'],
          ['Event feed', c.feed, 'GET /explore/api/events?after=0'],
        ].map(([name, on, info]) => (
          <article key={String(name)} className="xp-box">
            <h3>
              <Radio size={19} /> {name}
            </h3>
            <strong>{on ? 'Configured' : 'Off'}</strong>
            <small>{info}</small>
          </article>
        ))}
      </div>
      <p>
        Checkout · {ctx.data.checkoutMode} &nbsp; Interview coach · {ctx.data.coach || 'Off'}
      </p>
      <h2>Delivery log</h2>
      {c.events.length ? (
        c.events.map((e) => (
          <article className="xp-box" key={e.id}>
            <div className="xp-row xp-between">
              <strong>
                #{e.id} · {e.kind} · {e.stage}
              </strong>
              <small>{stamp(e.occurredAt)} IST</small>
            </div>
            <p>
              Listing #{e.listing} {e.application && ' · Application #' + e.application}
            </p>
            {c.deliveries
              .filter((d) => d.id === e.id)
              .map((d) => (
                <div className="xp-row" key={d.channel}>
                  <b>{d.channel}</b>
                  <span className="xp-status">{d.state}</span>
                  <small>
                    {d.attempts} attempts {d.status ? ' · HTTP ' + d.status : ''}
                    {d.state === 'Pending' && ' · Next check ' + stamp(d.retryAt)}
                  </small>
                  {d.state === 'Failed' && (
                    <button
                      disabled={ctx.busy}
                      onClick={() => ctx.act('integrations/retry', { id: e.id, channel: d.channel })}
                    >
                      Retry delivery
                    </button>
                  )}
                </div>
              ))}
          </article>
        ))
      ) : (
        <Empty>No delivery events yet.</Empty>
      )}
    </>
  );
}
