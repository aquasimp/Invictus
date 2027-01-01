import { useState } from 'react';
import { ArrowRight, ArrowUpRight, CalendarCheck, Check, Plus, UsersRound } from 'lucide-react';
import {
  badge,
  conflicts,
  fields,
  itemUrl,
  stamp,
  studioUrl,
  tour,
  type Application,
  type Context,
  type Item,
  type Listing,
} from './model';
import { AddCalendar, Back, Empty, External, Grid, Heading, Join, Pills, Share } from './shared';
import { EntryCard } from './Network';
import { Ledger, Pending, CandidateReview } from './Platform';
import { Exam, ExamEditor, collectExam } from './Screening';

const actions: Record<string, string[]> = {
  Applied: ['Shortlisted', 'Declined'],
  Shortlisted: ['Interview', 'Offered', 'Declined'],
  Interview: ['Offered', 'Declined'],
  Booked: ['Cancelled by host'],
};
const labels: Record<string, string> = {
  Shortlisted: 'Shortlist',
  Declined: 'Decline',
  Interview: 'Invite to interview',
  Offered: 'Make offer',
  'Cancelled by host': 'Cancel booking',
};

function MyResponse({
  ctx,
  a,
  l,
  detail = false,
}: {
  ctx: Context;
  a: Application;
  l: Listing;
  detail?: boolean;
}) {
  const change = (next: string) => {
    if (confirm('Change your response to “' + next + '”?'))
      ctx.act('decide', { listing: l.id, id: a.id, expected: a.stage, next });
  };
  return (
    <article className="xp-box">
      <div className="xp-row xp-between">
        <b className="xp-status">{a.stage}</b>
        <small>{stamp(a.updatedAt)}</small>
      </div>
      {!detail && (
        <h3>
          <a href={itemUrl('job-' + l.id)}>
            {l.title} <ArrowUpRight size={16} />
          </a>
        </h3>
      )}
      {a.note && (
        <div className="xp-result">
          <strong>Message from {l.company}</strong>
          <p className="xp-prose">{a.note}</p>
        </div>
      )}
      {a.stage === 'Payment pending' && <Pending ctx={ctx} listing={l.id} />}
      {a.stage === 'Interview' && (
        <a className="xp-btn" href={'/explore/interview?listing=' + l.id}>
          AI interview
        </a>
      )}
      {a.stage === 'Booked' && l.startsAt && (
        <>
          <p>
            {stamp(l.startsAt)} IST · {l.duration} min · {l.location || l.mode}
          </p>
          {a.meeting && <External url={a.meeting}>Join session</External>}
          <AddCalendar
            entry={{
              title: l.title,
              start: l.startsAt,
              end: l.startsAt + l.duration! * 60000,
              href: itemUrl('job-' + l.id),
            }}
          />
          {l.startsAt > ctx.data.now && (
            <button className="alt" onClick={() => change('Cancelled')}>
              Cancel booking
            </button>
          )}
        </>
      )}
      {detail && a.pitch && (
        <>
          <h3>Your response</h3>
          <p className="xp-prose">{a.pitch}</p>
          {a.link && <External url={a.link}>Work sample</External>}
        </>
      )}
      {['Applied', 'Shortlisted', 'Interview'].includes(a.stage) && (
        <button className="alt" onClick={() => change('Withdrawn')}>
          Withdraw application
        </button>
      )}
      {a.stage === 'Offered' && (
        <div className="xp-row">
          <button onClick={() => change('Accepted')}>Accept offer</button>
          <button className="alt" onClick={() => change('Turned down')}>
            Turn down
          </button>
        </div>
      )}
    </article>
  );
}

export function Respond({ ctx, item, listing: l }: { ctx: Context; item: Item; listing: Listing }) {
  const { data } = ctx;
  const own = data.applications?.find((a) => a.listing === l.id);
  const conflict = conflicts(data, l);
  const booking = !!l.startsAt;
  const full = l.seats != null && l.booked >= l.seats;
  const needs = l.assessment && !data.profile?.badges.includes(l.assessment);
  const exam = data.exam;
  const projects = data.entries?.filter((e) => e.author === data.profile?.id) || [];
  const [link, setLink] = useState(l.blind ? '' : data.profile?.portfolio || '');
  if (l.managed)
    return (
      <div className="xp-box">
        <h2>You manage this opportunity</h2>
        <a className="xp-btn" href={studioUrl(l.id)}>
          Manage responses <ArrowRight size={16} />
        </a>
      </div>
    );
  if (own && !['Cancelled', 'Payment expired'].includes(own.stage))
    return <MyResponse ctx={ctx} a={own} l={l} detail />;
  return (
    <section className="xp-box">
      <h2>{booking ? 'Book a seat' : l.kind === 'Competition' ? 'Enter competition' : 'Apply now'}</h2>
      {l.fee > 0 && (
        <p>
          ₹{l.fee} per seat · {data.checkoutMode} checkout. Cancel before the start for a full refund.
        </p>
      )}
      {!booking && data.profile && (
        <a className="xp-link" href={'/explore/interview?listing=' + l.id}>
          {tour ? 'Practise an interview' : 'Practise an AI interview'}
        </a>
      )}
      {booking && (
        <p>
          {l.seats! - l.booked} of {l.seats} {l.seats === 1 ? 'seat' : 'seats'} available
        </p>
      )}
      {exam && !data.profile && (
        <p>
          Timed assessment · {exam.count} questions · {exam.minutes} min · One attempt
        </p>
      )}
      {own && <p>Your previous booking is no longer active.</p>}
      {l.fee > 0 && l.closesAt - data.now < 32 * 60000 && !item.closed ? (
        <Empty>Paid registration ends 32 minutes before the deadline to allow checkout.</Empty>
      ) : item.closed || full ? (
        <Empty>{full ? 'All seats are booked.' : 'This opportunity is closed.'}</Empty>
      ) : !ctx.shell.user ? (
        <Join />
      ) : !data.profile ? (
        <p>Sign in as a participant to respond.</p>
      ) : conflict ? (
        <Empty>
          Overlaps with{' '}
          <a className="xp-link" href={conflict.href}>
            {conflict.title}
          </a>
          . Check your agenda before booking.
        </Empty>
      ) : l.codingTask && !data.solutions?.some((s) => s.key === l.codingTask && s.solved) ? (
        <>
          <p>Pass the JavaScript challenge before responding.</p>
          <a className="xp-btn" href={'/explore/code/' + l.codingTask}>
            {data.tasks.find((t) => t.key === l.codingTask)?.title} <ArrowRight size={16} />
          </a>
        </>
      ) : needs ? (
        <>
          <p>Earn a 3/3 in {badge(data, l.assessment)} before responding. Retakes are available.</p>
          <a className="xp-btn" href={itemUrl('lab-' + l.assessment)}>
            Start skill check <ArrowRight size={16} />
          </a>
        </>
      ) : exam && (exam.score === null || exam.score < exam.passMark) ? (
        <Exam ctx={ctx} listing={l.id} />
      ) : (
        <form
          className="xp-form"
          onSubmit={(e) => {
            e.preventDefault();
            ctx.act('apply', {
              listing: l.id,
              pitch: fields(e.currentTarget).pitch,
              link: booking ? '' : link,
            });
          }}
        >
          {exam && <Exam ctx={ctx} listing={l.id} />}
          {l.blind && (
            <div className="xp-result">
              Blind first review. Leave identifying details out of your pitch. Your name, email and link are
              hidden until shortlisting.
            </div>
          )}
          <label>
            {booking
              ? 'Question for the host (optional)'
              : l.kind === 'Competition'
                ? 'Describe your submission'
                : 'Why are you a good fit?'}
            <textarea name="pitch" rows={5} required={!booking} maxLength={2000} />
          </label>
          {!booking && (
            <>
              {projects.length > 0 && (
                <label>
                  Use a project link
                  <select defaultValue="" onChange={(e) => setLink(e.target.value)}>
                    <option value="">Choose a saved project</option>
                    {projects.map((e) => (
                      <option value={e.link} key={e.id}>
                        {e.title}
                      </option>
                    ))}
                  </select>
                </label>
              )}
              <label>
                {l.kind === 'Competition' ? 'Submission URL' : 'Résumé or portfolio URL (optional)'}
                <input
                  type="url"
                  name="link"
                  value={link}
                  onChange={(e) => setLink(e.target.value)}
                  placeholder="https://"
                  required={l.kind === 'Competition'}
                  maxLength={600}
                />
              </label>
            </>
          )}
          <p>
            Submitting shares your name, email, skills, practice badges and response with the host and
            administrators.
          </p>
          <button disabled={ctx.busy}>
            {l.fee > 0
              ? 'Pay ₹' + l.fee
              : booking
                ? 'Confirm booking'
                : l.kind === 'Competition'
                  ? 'Submit entry'
                  : 'Submit application'}{' '}
            <ArrowRight size={16} />
          </button>
        </form>
      )}
    </section>
  );
}

export function Activity({ ctx }: { ctx: Context }) {
  const { data, saved, items } = ctx;
  const applications = data.applications || [];
  const projects = data.entries?.filter((e) => e.author === data.profile?.id) || [];
  const bookmarked = items.filter((i) => saved.includes(i.key));
  const deadlines = bookmarked.filter(
    (i) => !i.closed && i.when && i.when > data.now && !applications.some((a) => a.listing === i.listing?.id),
  );
  const agenda = [
    ...(data.agenda || []).filter((e) => (e.end ?? e.start) > data.now),
    ...deadlines.map((i) => ({
      title: (i.kind === 'Campus' ? 'Starts · ' : 'Deadline · ') + i.title,
      start: i.when!,
      end: null,
      href: itemUrl(i.key),
    })),
  ].sort((a, b) => a.start - b.start);
  return (
    <>
      <Heading title="My activity" sub="Your applications, sessions, saved opportunities and projects.">
        {data.profile && (
          <a className="xp-btn alt" href="/participant/events">
            Campus registrations <ArrowUpRight size={16} />
          </a>
        )}
      </Heading>
      {data.profile && (
        <section className="xp-box">
          <h3>Opportunity alerts</h3>
          <p>Get an inbox update when a new listing matches a skill, organisation, location or role.</p>
          <form
            className="xp-row"
            onSubmit={(e) => {
              e.preventDefault();
              ctx.act('alert', { keyword: fields(e.currentTarget).keyword, add: true });
            }}
          >
            <input
              aria-label="Alert keyword"
              placeholder="e.g. Design"
              name="keyword"
              required
              maxLength={60}
            />
            <button disabled={ctx.busy}>Create alert</button>
          </form>
          {!!data.alerts?.length && (
            <div className="xp-row">
              {data.alerts.map((keyword) => (
                <button
                  key={keyword}
                  className="alt"
                  aria-label={'Remove alert ' + keyword}
                  onClick={() => ctx.act('alert', { keyword, add: false })}
                >
                  {keyword} ×
                </button>
              ))}
            </div>
          )}
        </section>
      )}
      {agenda.length > 0 && (
        <section className="xp-box">
          <h2>
            <CalendarCheck size={21} /> Coming up
          </h2>
          {agenda.map((a, i) => (
            <div className="xp-row xp-between xp-line" key={i}>
              <div>
                <a href={a.href} className="xp-link">
                  {a.title}
                </a>
                <p>{stamp(a.start)} IST</p>
              </div>
              <AddCalendar entry={a} />
            </div>
          ))}
        </section>
      )}
      {data.profile && (
        <>
          <h2>
            Applications & bookings <small>{applications.length}</small>
          </h2>
          {applications.length ? (
            <div className="xp-grid">
              {applications.map((a) => (
                <MyResponse key={a.id} a={a} ctx={ctx} l={data.listings.find((l) => l.id === a.listing)!} />
              ))}
            </div>
          ) : (
            <Empty>
              <a className="xp-link" href="/explore">
                Explore opportunities <ArrowRight size={16} />
              </a>
            </Empty>
          )}
        </>
      )}
      <Ledger ctx={ctx} />
      <h2>
        Saved <small>{bookmarked.length}</small>
      </h2>
      {bookmarked.length ? (
        <Grid ctx={ctx} items={bookmarked} />
      ) : (
        <Empty>Use the bookmark on an opportunity to save it here.</Empty>
      )}
      {data.profile && (
        <>
          <h2>
            My projects <small>{projects.length}</small>
          </h2>
          {projects.length ? (
            <div className="xp-grid">
              {projects.map((e) => (
                <EntryCard key={e.id} entry={e} ctx={ctx} />
              ))}
            </div>
          ) : (
            <Empty>
              <a className="xp-link" href="/explore/learn">
                Try a portfolio brief <ArrowRight size={16} />
              </a>
            </Empty>
          )}
        </>
      )}
    </>
  );
}

function Publish({ ctx }: { ctx: Context }) {
  const [count, setCount] = useState(0);
  const [kind, choose] = useState('Job');
  const [mode, change] = useState('Remote');
  const booking = ['Mentorship', 'Workshop'].includes(kind);
  return (
    <form
      className="xp-box xp-form"
      onSubmit={(e) => {
        e.preventDefault();
        const f = fields(e.currentTarget);
        const exam = collectExam(count, f);
        for (const name of Object.keys(f))
          if (/^(monitored|minutes|passMark|prompt\d+|option\d+-\d|answer\d+)$/.test(name)) delete f[name];
        ctx.act(
          'publish',
          {
            ...f,
            fee: Number(f.fee || 0),
            exam,
            closesAt: Date.parse(f.closesAt + ':00+05:30'),
            startsAt: booking ? Date.parse(f.startsAt + ':00+05:30') : null,
            duration: booking ? Number(f.duration) : null,
            seats: booking ? Number(f.seats) : null,
            blind: !!f.blind,
          },
          undefined,
          true,
        );
      }}
    >
      <h2>New opportunity</h2>
      <div className="xp-fields">
        <label>
          Type
          <select name="kind" value={kind} onChange={(e) => choose(e.target.value)}>
            {ctx.data.kinds.map((k) => (
              <option key={k}>{k}</option>
            ))}
          </select>
        </label>
        <label>
          Mode
          <select name="mode" value={mode} onChange={(e) => change(e.target.value)}>
            <option>Remote</option>
            <option>Hybrid</option>
            <option>On site</option>
          </select>
        </label>
        <label>
          Title
          <input name="title" maxLength={100} required />
        </label>
        <label>
          {booking ? 'Host or mentor' : 'Organisation'}
          <input name="company" maxLength={100} required />
        </label>
        {mode !== 'Remote' && (
          <label>
            Venue or location
            <input name="location" maxLength={100} required />
          </label>
        )}
        <label>
          Compensation or reward
          <input
            name="reward"
            maxLength={100}
            placeholder={booking ? 'Free session' : 'Salary, stipend or prize'}
          />
        </label>
        <label>
          Deadline (IST)
          <input name="closesAt" type="datetime-local" required />
        </label>
        {booking && (
          <>
            <label>
              Session start (IST)
              <input name="startsAt" type="datetime-local" required />
            </label>
            <label>
              Length in minutes
              <input name="duration" type="number" min={10} max={480} defaultValue={30} required />
            </label>
            <label>
              Seats
              <input name="seats" type="number" min={1} max={10000} defaultValue={1} required />
            </label>
            <label>
              Private session link
              <input
                name="meeting"
                type="url"
                maxLength={600}
                placeholder="https://"
                required={mode !== 'On site'}
              />
            </label>
          </>
        )}
        <label>
          Skills, separated by commas
          <input name="skills" required maxLength={240} placeholder="SQL, Analytics" />
        </label>
        <label>
          Eligibility
          <input name="eligibility" required maxLength={240} placeholder="Who should apply?" />
        </label>
      </div>
      <label>
        Description and instructions
        <textarea rows={6} name="description" required maxLength={4000} />
      </label>
      <label>
        Required practice badge
        <select name="assessment">
          <option value="">No prerequisite</option>
          {ctx.data.lessons.map((l) => (
            <option value={l.key} key={l.key}>
              {l.skill} · 3/3
            </option>
          ))}
        </select>
      </label>
      {!booking && (
        <label className="xp-check">
          <input type="checkbox" name="blind" />
          Hide names, email and work links until shortlisting
        </label>
      )}
      {booking &&
        (ctx.data.checkoutMode === 'Off' ? (
          <p>Free bookings only. Connect Stripe on the server to enable paid seats.</p>
        ) : (
          <label>
            Fee per seat in INR · {ctx.data.checkoutMode}
            <input name="fee" type="number" min={0} max={50000} defaultValue={0} />
            <small>
              Use 0 for free or ₹50–50,000. Keep intake open for at least 33 minutes. Checkout holds last 32
              minutes.
            </small>
          </label>
        ))}
      <label>
        Required coding challenge
        <select name="codingTask">
          <option value="">No coding prerequisite</option>
          {ctx.data.tasks.map((t) => (
            <option key={t.key} value={t.key}>
              {t.title} · JavaScript
            </option>
          ))}
        </select>
      </label>
      <ExamEditor count={count} set={setCount} />
      <p>Publish immediately. Details stay fixed for applicants. You can close intake at any time.</p>
      <button disabled={ctx.busy}>
        Publish opportunity <ArrowRight size={16} />
      </button>
    </form>
  );
}

function Candidate({ a, l, ctx }: { a: Application; l: Listing; ctx: Context }) {
  const possible = l.startsAt && l.startsAt <= ctx.data.now ? [] : actions[a.stage] || [];
  const [next, set] = useState(possible[0]);
  return (
    <article className="xp-box">
      <div className="xp-row xp-between">
        <h3>{a.name}</h3>
        <b className="xp-status">{a.stage}</b>
      </div>
      <small>Received {stamp(a.sentAt)} IST</small>
      {a.email && <p>{a.email}</p>}
      <Pills value={a.skills} />
      {a.proofs && (
        <strong>
          <Check size={15} /> Practice badges · {a.proofs}
        </strong>
      )}
      {a.pitch && <p className="xp-prose">{a.pitch}</p>}
      {a.link && <External url={a.link}>Open work sample</External>}
      {a.note && <p>Last update · {a.note}</p>}
      <CandidateReview ctx={ctx} listing={l.id} application={a.id} />
      {possible.length > 0 && (
        <form
          className="xp-form"
          onSubmit={(e) => {
            e.preventDefault();
            const f = fields(e.currentTarget);
            if (confirm(labels[next] + ' for ' + a.name + '?'))
              ctx.act('decide', { listing: l.id, id: a.id, expected: a.stage, next, note: f.note });
          }}
        >
          <label>
            Decision
            <select name="next" value={next} onChange={(e) => set(e.target.value)}>
              {possible.map((k) => (
                <option key={k} value={k}>
                  {labels[k]}
                </option>
              ))}
            </select>
          </label>
          <label>
            Message to participant
            <textarea
              rows={3}
              name="note"
              placeholder="Feedback or next steps"
              required={['Interview', 'Offered', 'Cancelled by host'].includes(next)}
              maxLength={1000}
            />
          </label>
          <button disabled={ctx.busy}>{labels[next]}</button>
        </form>
      )}
    </article>
  );
}

export function Studio({ ctx }: { ctx: Context }) {
  const { data } = ctx;
  const [create, set] = useState(false);
  const [stage, filter] = useState('');
  const [query, search] = useState('');
  const owned = data.listings.filter((l) => l.managed);
  if (!data.key)
    return (
      <>
        <Heading title="Host studio" sub="Publish opportunities, review applicants and manage bookings.">
          <button onClick={() => set(!create)}>
            {!create && <Plus size={16} />}
            {create ? 'Cancel' : 'New opportunity'}
          </button>
        </Heading>
        {create && <Publish ctx={ctx} />}
        <div className="xp-row">
          {ctx.shell.isAdmin && (
            <a className="xp-btn alt" href="/explore/integrations">
              Integrations
            </a>
          )}
          <a className="xp-btn alt" href="/organiser/events/new?type=Hackathon">
            Create hackathon
          </a>
          <a className="xp-btn alt" href="/organiser/events/new">
            Create campus event
          </a>
          <a className="xp-btn alt" href="/organiser/events">
            Manage events
          </a>
        </div>
        <h2>
          Your listings <small>{owned.length}</small>
        </h2>
        {owned.length ? (
          <div className="xp-grid">
            {owned.map((l) => (
              <a className="xp-box xp-notice" key={l.id} href={studioUrl(l.id)}>
                <div className="xp-row xp-between">
                  <small>
                    {l.kind} · {l.company}
                  </small>
                  <b className="xp-status">{l.closed || l.closesAt <= data.now ? 'Closed' : 'Open'}</b>
                </div>
                <h3>
                  {l.title} <ArrowUpRight size={18} />
                </h3>
                <p>{l.seats ? l.booked + ' of ' + l.seats + ' booked' : 'Deadline · ' + stamp(l.closesAt)}</p>
              </a>
            ))}
          </div>
        ) : (
          <Empty>No opportunities published yet.</Empty>
        )}
      </>
    );
  const l = owned.find((l) => l.id === Number(data.key));
  if (!l)
    return (
      <Empty>
        Listing unavailable.{' '}
        <a href="/explore/studio" className="xp-link">
          Host studio
        </a>
      </Empty>
    );
  const pipeline = data.pipeline || [];
  const stages = [...new Set(pipeline.map((a) => a.stage))];
  const visible = pipeline.filter(
    (a) =>
      (!stage || stage === a.stage) &&
      [a.name, a.skills, a.pitch, a.proofs].join(' ').toLowerCase().includes(query.toLowerCase()),
  );
  return (
    <>
      <Back label="Host studio" href="/explore/studio" />
      <Heading
        title={l.title}
        sub={
          l.company +
          ' · ' +
          l.kind +
          ' · ' +
          (l.closed || l.closesAt <= data.now ? 'Closed' : 'Open until ' + stamp(l.closesAt) + ' IST')
        }
      >
        <div className="xp-row">
          <Share url={itemUrl('job-' + l.id)} />
          <a className="xp-btn alt" href={itemUrl('job-' + l.id)}>
            View listing
          </a>
          {l.closesAt > data.now && (
            <button disabled={ctx.busy} onClick={() => ctx.act('status', { listing: l.id, closed: !l.closed })}>
              {l.closed ? 'Reopen intake' : 'Close intake'}
            </button>
          )}
        </div>
      </Heading>
      <Ledger ctx={ctx} />
      {l.blind && <p>Blind review is on. Shortlist a candidate to see their identity and work link.</p>}
      <div className="xp-row xp-between">
        <h2>
          <UsersRound size={21} /> Responses <small>{pipeline.length}</small>
        </h2>
        <input
          type="search"
          aria-label="Search responses"
          value={query}
          placeholder="Search skills or pitches"
          onChange={(e) => search(e.target.value)}
        />
      </div>
      <div className="xp-categories">
        <button aria-pressed={!stage} onClick={() => filter('')}>
          All
        </button>
        {stages.map((k) => (
          <button key={k} onClick={() => filter(k)} aria-pressed={stage === k}>
            {k} · {pipeline.filter((a) => a.stage === k).length}
          </button>
        ))}
      </div>
      {visible.length ? (
        <div className="xp-grid">
          {visible.map((a) => (
            <Candidate ctx={ctx} a={a} l={l} key={a.id} />
          ))}
        </div>
      ) : (
        <Empty>No responses here yet.</Empty>
      )}
    </>
  );
}
