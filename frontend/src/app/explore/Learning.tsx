import { useState } from 'react';
import { ArrowRight, Award, Check, Clock3, GraduationCap, Orbit, RotateCcw } from 'lucide-react';
import {
  fields,
  itemUrl,
  matched,
  stamp,
  tags,
  type Context,
  type Item,
  type Lesson,
  type Brief,
  type Result,
} from './model';
import { Back, Cover, Grid, Heading, Join, Pills, Save, Share, AddCalendar } from './shared';
import { EntryCard } from './Network';
import { Respond } from './Hiring';

import { PracticeLinks } from './Platform';
export function Learn({ ctx }: { ctx: Context }) {
  const { items, data } = ctx;
  const completed = data.profile?.badges.length || 0;
  const day = Math.floor((data.now + 19800000) / 86400000);
  const daily = data.lessons[day % data.lessons.length];
  const active = items.filter((i) => i.listing && !i.closed);
  const gaps = data.lessons
    .map((l) => ({
      lesson: l,
      openings: active.filter(
        (i) =>
          tags(i.skills).some((s) => s.toLowerCase() === l.skill.toLowerCase()) ||
          i.listing?.assessment === l.key,
      ).length,
    }))
    .filter((g) => !data.profile?.badges.includes(g.lesson.key) && g.openings > 0)
    .sort((a, b) => b.openings - a.openings);
  return (
    <>
      <Heading
        title="Learn & practice"
        sub="Study a short lesson, test yourself and add a perfect score to your profile."
      />
      <PracticeLinks ctx={ctx} />
      <div className="xp-split">
        <section className="xp-box xp-feature">
          <span className="xp-label">
            <Orbit size={16} /> Today’s drill · {daily.skill}
          </span>
          <h2>{daily.title}</h2>
            <a className="xp-accent" href={itemUrl('lab-' + daily.key)}>
            Start practice <ArrowRight size={16} />
          </a>
        </section>
        <section className="xp-box">
          <h3>
            <Award size={19} /> Your practice record
          </h3>
          <h2>
            {completed} / {data.lessons.length} <small>skills mastered</small>
          </h2>
          <progress value={completed} max={data.lessons.length} aria-label="Mastered skills" />
          <p>
            {data.profile
              ? (data.scores || []).reduce((total, s) => total + s.attempts, 0) +
                ' attempts · Retakes keep your best score.'
              : 'A participant account saves your scores.'}
          </p>
        </section>
      </div>
      {gaps.length > 0 && (
        <section className="xp-box">
          <h3>Skills in demand</h3>
          <p>Open listings that mention a skill you haven’t mastered yet</p>
          <div className="xp-row">
            {gaps.map(({ lesson, openings }) => (
              <a key={lesson.key} href={itemUrl('lab-' + lesson.key)} className="xp-btn alt">
                {lesson.skill} · {openings} <ArrowRight size={14} />
              </a>
            ))}
          </div>
        </section>
      )}
      <h2>Practice tracks</h2>
      <Grid ctx={ctx} items={items.filter((i) => i.lesson)} />
      <h2>Build a portfolio project</h2>
      <Grid ctx={ctx} items={items.filter((i) => i.brief)} />
    </>
  );
}

function Quiz({ ctx, lesson }: { ctx: Context; lesson: Lesson }) {
  const [result, setResult] = useState<Result>();
  const [answers, setAnswers] = useState<number[]>([]);
  const old = ctx.data.scores?.find((s) => s.track === lesson.key);
  const opportunities = ctx.items.filter(
    (i) =>
      !i.closed &&
      i.listing &&
      (i.listing.assessment === lesson.key ||
        tags(i.skills).some((s) => s.toLowerCase() === lesson.skill.toLowerCase())),
  );
  return (
    <section className="xp-stack">
      <div className="xp-box">
        <h2>
          <GraduationCap size={22} /> Knowledge check
        </h2>
        {old && (
          <p>
            Previous best {old.best}/3 · {old.attempts} attempts
          </p>
        )}
        {!ctx.data.profile ? (
          <Join title="Use a participant account to practice" />
        ) : (
          <form
            className="xp-form"
            onSubmit={(e) => {
              e.preventDefault();
              const form = fields(e.currentTarget);
              const picked = lesson.questions.map((_, i) => Number(form['question' + i]));
              ctx
                .post<Result>('practice', { track: lesson.key, choices: picked.join(',') })
                .then((r) => {
                  setAnswers(picked);
                  setResult(r);
                  document.getElementById('quiz-start')?.scrollIntoView({ block: 'start' });
                })
                .catch(() => {});
            }}
          >
            <div id="quiz-start">
              {result && (
                <div role="status" className="xp-result">
                  <h2>
                    {result.score}/3 · {result.score === 3 ? 'Badge earned' : 'Review your answers'}
                  </h2>
                  <p>Best score {Math.max(result.score, old?.best || 0)}/3</p>
                </div>
              )}
            </div>
            {lesson.questions.map((q, i) => (
              <fieldset key={i}>
                <legend>
                  {i + 1}. {q.prompt}
                </legend>
                {q.options.map((v, j) => (
                  <label
                    key={j}
                    className="xp-option"
                    data-state={
                      result
                        ? j === result.review[i].correct
                          ? 'right'
                          : j === answers[i]
                            ? 'wrong'
                            : undefined
                        : undefined
                    }
                  >
                    <input type="radio" disabled={!!result} name={'question' + i} value={j} required />
                    {v}
                    {result && j === result.review[i].correct && <Check size={16} />}
                  </label>
                ))}
                {result && <p>{result.review[i].explanation}</p>}
              </fieldset>
            ))}
            {result ? (
              <div className="xp-row">
                <a className="xp-btn" href={location.pathname}>
                  <RotateCcw size={16} />
                  Try again
                </a>
                <a className="xp-btn alt" href="/explore/learn">
                  All tracks
                </a>
              </div>
            ) : (
              <button disabled={ctx.busy}>Check answers</button>
            )}
          </form>
        )}
      </div>
      {opportunities.length > 0 && (
        <div className="xp-box">
          <h3>Put {lesson.skill} to work</h3>
          {opportunities.map((i) => (
            <a className="xp-link" key={i.key} href={itemUrl(i.key)}>
              {i.title} <ArrowRight size={15} />
            </a>
          ))}
        </div>
      )}
    </section>
  );
}

function Project({ ctx, brief }: { ctx: Context; brief: Brief }) {
  const { profile, entries = [] } = ctx.data;
  const work = entries.find((e) => e.author === profile?.id && e.brief === brief.key);
  return (
    <section className="xp-stack">
      <div className="xp-box">
        <h2>{work ? 'Update your project' : 'Submit your project'}</h2>
        <p>{brief.deliverable}</p>
        {!profile ? (
          <Join />
        ) : (
          <form
            className="xp-form"
            onSubmit={(e) => {
              e.preventDefault();
              const f = fields(e.currentTarget);
              ctx.act(
                'entry',
                { brief: brief.key, title: f.title, summary: f.summary, link: f.link, shared: !!f.shared },
                '/explore/activity',
                true,
              );
            }}
          >
            <label>
              Project title
              <input name="title" maxLength={100} defaultValue={work?.title} required />
            </label>
            <label>
              What did you build?
              <textarea name="summary" rows={4} maxLength={1200} defaultValue={work?.summary} required />
            </label>
            <label>
              Demo or work sample
              <input
                name="link"
                type="url"
                maxLength={600}
                placeholder="https://"
                defaultValue={work?.link}
                required
              />
            </label>
            {profile.discoverable ? (
              <label className="xp-check">
                <input name="shared" type="checkbox" defaultChecked={work?.shared} />
                Publish on my profile and in Showcase
              </label>
            ) : (
              <p>
                Private to you.{' '}
                <a className="xp-link" href="/explore/profile">
                  Enable a public profile
                </a>{' '}
                to share this later.
              </p>
            )}
            {work && work.votes > 0 && <p>Editing your project clears votes on the previous version.</p>}
            <button disabled={ctx.busy}>Save project</button>
          </form>
        )}
      </div>
      {entries
        .filter((e) => e.shared && e.brief === brief.key)
        .map((e) => (
          <EntryCard ctx={ctx} entry={e} key={e.id} />
        ))}
    </section>
  );
}

export function Detail({ ctx, item }: { ctx: Context; item: Item }) {
  const hits = matched(ctx.data, item);
  const missing = tags(item.skills).filter((s) => !hits.includes(s));
  const lessons = ctx.data.lessons.filter((l) =>
    missing.some((t) => t.toLowerCase() === l.skill.toLowerCase()),
  );
  const date = item.when;
  const l = item.listing;
  return (
    <>
      <Back />
      <div className="xp-split xp-detail">
        <div className="xp-stack">
          <article className="xp-box xp-lead">
            <Cover item={item} />
            <div className="xp-row xp-between">
              <strong>{item.company}</strong>
              <div className="xp-row">
                <Share />
                <Save item={item} ctx={ctx} />
              </div>
            </div>
            <h1>{item.title}</h1>
            <p>{[item.mode, l?.location, l?.reward].filter(Boolean).join(' · ')}</p>
            {date && (
              <p className="xp-info">
                <Clock3 size={16} />
                {item.closed ? 'Closed' : item.kind === 'Campus' ? 'Starts' : 'Closes'} · {stamp(date)} IST
              </p>
            )}
            {l?.startsAt && (
              <h3>
                {stamp(l.startsAt)} IST · {l.duration} min
              </h3>
            )}
            <Pills value={item.skills} highlights={hits} />
            <p className="xp-prose">
              {item.description || 'See the event page for the full programme and registration details.'}
            </p>
            {l && (
              <>
                <h3>Who can apply</h3>
                <p>{l.eligibility}</p>
              </>
            )}
            {item.href && (
              <a className="xp-btn" href={item.href}>
                Open {item.kind === 'Campus' ? 'campus event' : 'hackathon'} <ArrowRight size={16} />
              </a>
            )}
            {date && !item.closed && (
              <AddCalendar
                entry={{
                  title: (item.kind === 'Campus' ? '' : 'Deadline · ') + item.title,
                  start: date,
                  end: null,
                  href: itemUrl(item.key),
                }}
              />
            )}
          </article>
          {!!item.skills && !item.lesson && (
            <div className="xp-box">
              <h2>Skill match</h2>
              {ctx.data.profile ? (
                <>
                  <p>
                    {hits.length} of {tags(item.skills).length} tags match your profile or practice badges.
                  </p>
                  <progress
                    value={hits.length}
                    max={Math.max(1, tags(item.skills).length)}
                    aria-label="Skill match"
                  />
                  {missing.length > 0 && <p>Explore next · {missing.join(', ')}</p>}
                  {lessons.map((l) => (
                    <a key={l.key} className="xp-link" href={itemUrl('lab-' + l.key)}>
                      Practice {l.skill} <ArrowRight size={15} />
                    </a>
                  ))}
                  <a
                    className="xp-link"
                    href={'/explore/people?skills=' + encodeURIComponent(missing.join(','))}
                  >
                    Find complementary teammates <ArrowRight size={15} />
                  </a>
                </>
              ) : (
                <p>Use a participant profile to compare your skills with this opportunity.</p>
              )}
            </div>
          )}
        </div>
        {item.lesson ? (
          <Quiz ctx={ctx} lesson={item.lesson} />
        ) : item.brief ? (
          <Project ctx={ctx} brief={item.brief} />
        ) : l ? (
          <Respond ctx={ctx} item={item} listing={l} />
        ) : (
          <section className="xp-box">
            <h2>Get ready</h2>
            <p>Check the event page for eligibility, team size and registration windows.</p>
            <a className="xp-btn" href="/explore/people">
              Find teammates
            </a>
            <a className="xp-btn alt" href="/explore/learn">
              Practice a skill
            </a>
          </section>
        )}
      </div>
    </>
  );
}
