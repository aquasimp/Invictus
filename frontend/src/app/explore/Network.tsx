import { useEffect, useState } from 'react';
import { ArrowUpRight, Check, Heart, MessageSquare, Printer, Send, UsersRound } from 'lucide-react';
import {
  common,
  exploreRequest,
  fields,
  itemUrl,
  personUrl,
  skills,
  stamp,
  tags,
  type Context,
  type Entry,
  type Profile,
  type Connection,
} from './model';
import { Back, Badges, Empty, External, Heading, Join, Pills, Share } from './shared';
import { Squad } from './Squad';

export function EntryCard({ ctx, entry: e }: { ctx: Context; entry: Entry }) {
  const mine = ctx.data.profile?.id === e.author;
  return (
    <article className="xp-box">
      <div className="xp-row xp-between">
        <a className="xp-link" href={itemUrl('brief-' + e.brief)}>
          {ctx.data.briefs.find((b) => b.key === e.brief)?.title}
        </a>
        {mine && <b className="xp-status">{e.shared ? 'Public' : 'Private'}</b>}
      </div>
      <h3>{e.title}</h3>
      {!mine && (
        <a className="xp-link" href={personUrl(e.author)}>
          {e.name} <ArrowUpRight size={14} />
        </a>
      )}
      <p className="xp-prose">{e.summary}</p>
      <External url={e.link}>Open project</External>
      <div className="xp-row xp-between">
        {mine && (
          <a className="xp-btn alt" href={itemUrl('brief-' + e.brief)}>
            Edit project
          </a>
        )}
        {ctx.data.profile && !mine ? (
          <button
            className="alt"
            aria-pressed={e.voted}
            disabled={ctx.busy}
            onClick={() => ctx.act('vote', { id: e.id, add: !e.voted })}
          >
            <Heart size={15} fill={e.voted ? 'currentColor' : 'none'} />
            {e.votes} {e.voted ? 'Liked' : 'Like'}
          </button>
        ) : (
          <small>{e.votes} likes</small>
        )}
      </div>
    </article>
  );
}

export function Showcase({ ctx }: { ctx: Context }) {
  const [brief, filter] = useState('');
  const entries = ctx.data.entries?.filter((e) => e.shared && (!brief || brief === e.brief)) || [];
  return (
    <>
      <Heading title="Project showcase" sub="Community projects, ranked by participant votes.">
        <a className="xp-btn" href="/explore/learn">
          Pick a project brief <ArrowUpRight size={17} />
        </a>
      </Heading>
      <div className="xp-categories">
        <button aria-pressed={!brief} onClick={() => filter('')}>
          All projects
        </button>
        {ctx.data.briefs.map((b) => (
          <button key={b.key} onClick={() => filter(b.key)} aria-pressed={brief === b.key}>
            {b.title}
          </button>
        ))}
      </div>
      {entries.length ? (
        <div className="xp-grid">
          {entries.map((e) => (
            <EntryCard ctx={ctx} key={e.id} entry={e} />
          ))}
        </div>
      ) : (
        <Empty>
          <h3>Be the first to share a build</h3>
          <p>Save a project with sharing turned on to appear here.</p>
          <a className="xp-btn" href={brief ? itemUrl('brief-' + brief) : '/explore/learn'}>
            Start building
          </a>
        </Empty>
      )}
      {ctx.shell.judgedActive && (
        <a className="xp-link" href="/projects">
          View hackathon projects <ArrowUpRight size={15} />
        </a>
      )}
    </>
  );
}

function BioCard({ ctx, p, highlights = [] }: { ctx: Context; p: Profile; highlights?: string[] }) {
  return (
    <section className="xp-box xp-bio">
      <div className="xp-row">
        <span className="xp-avatar">{p.name.charAt(0).toUpperCase()}</span>
        <div>
          <h2>{p.name}</h2>
          <p>{p.headline || 'Participant'}</p>
        </div>
      </div>
      {p.about && <p className="xp-prose">{p.about}</p>}
      <Pills value={p.skills} highlights={highlights} />
      <Badges ctx={ctx} p={p} />
      {p.seeking && <p>Looking for · {p.seeking}</p>}
      {p.portfolio && <External url={p.portfolio}>Portfolio</External>}
    </section>
  );
}

export function ProfileEditor({ ctx }: { ctx: Context }) {
  const p = ctx.data.profile!;
  return (
    <>
      <Heading title="Career profile" sub="Your profile is separate from your hackathon registration.">
        <div className="xp-row">
          {p.discoverable && <Share url={personUrl(p.id)} />}
          <button className="alt" onClick={() => window.print()}>
            <Printer size={16} />
            Print résumé
          </button>
        </div>
      </Heading>
      <div className="xp-split xp-resume">
        <div className="xp-stack">
          <BioCard p={p} ctx={ctx} />
          {ctx.data.entries
            ?.filter((e) => e.author === p.id && e.shared)
            .map((e) => (
              <EntryCard ctx={ctx} key={e.id} entry={e} />
            ))}
        </div>
        <form
          className="xp-box xp-form"
          onSubmit={(e) => {
            e.preventDefault();
            const f = fields(e.currentTarget);
            ctx.act('profile', { ...f, discoverable: !!f.discoverable }, undefined, true);
          }}
        >
          <h2>Edit profile</h2>
          <label>
            Headline
            <input
              name="headline"
              required
              maxLength={120}
              defaultValue={p.headline || ''}
              placeholder="Product designer · final year"
            />
          </label>
          <label>
            Skills, separated by commas
            <input
              name="skills"
              required
              maxLength={240}
              defaultValue={p.skills}
              placeholder="Design, SQL, Java"
            />
          </label>
          <label>
            Teammate skills you need
            <input
              name="seeking"
              defaultValue={p.seeking || ''}
              maxLength={160}
              placeholder="Research, Analytics"
            />
          </label>
          <label>
            About you
            <textarea name="about" rows={5} defaultValue={p.about || ''} maxLength={1200} />
          </label>
          <label>
            Portfolio URL
            <input
              name="portfolio"
              type="url"
              maxLength={600}
              defaultValue={p.portfolio || ''}
              placeholder="https://"
            />
          </label>
          <label className="xp-check">
            <input type="checkbox" name="discoverable" defaultChecked={p.discoverable} />
            Show my profile publicly and allow teammate requests
          </label>
          <p>
            This shares your name, profile fields and practice badges. Your account email stays private.
            Switching off hides shared projects and removes pending requests. Existing chats stay open until
            closed.
          </p>
          <button disabled={ctx.busy}>Save profile</button>
        </form>
      </div>
    </>
  );
}

export function People({ ctx }: { ctx: Context }) {
  const { data } = ctx;
  const [q, search] = useState('');
  const [needs, set] = useState(
    new URLSearchParams(location.search).get('skills') || data.profile?.seeking || '',
  );
  const candidates = (data.people || [])
    .map((p) => {
      const adds = common(tags(needs), skills(data, p));
      const gives = common(tags(p.seeking), skills(data));
      return { p, adds, gives, rank: adds.length * 2 + gives.length };
    })
    .filter(({ p }) =>
      [p.name, p.headline, p.about, p.skills, p.seeking, ...skills(data, p)]
        .join(' ')
        .toLowerCase()
        .includes(q.toLowerCase().trim()),
    )
    .sort((a, b) => b.rank - a.rank);
  return (
    <>
      <Heading
        title="Find your teammates"
        sub="Rank people by the skills they can add and the ones you can offer in return."
      >
        {ctx.shell.canOrganise ? (
          <a className="xp-btn" href="/explore/studio">
            Manage opportunities
          </a>
        ) : data.profile ? (
          <a className="xp-btn" href="/explore/profile">
            {data.profile.discoverable ? 'Edit my profile' : 'Join the directory'}
          </a>
        ) : ctx.shell.judgedActive ? (
          <a className="xp-btn" href="/teams">
            Hackathon teams
          </a>
        ) : null}
      </Heading>
      <div className="xp-box xp-fields">
        <label>
          Search profiles
          <input
            type="search"
            placeholder="Name, skill or interest"
            value={q}
            onChange={(e) => search(e.target.value)}
          />
        </label>
        <label>
          Skills needed for your team
          <input value={needs} placeholder="Java, Design" onChange={(e) => set(e.target.value)} />
        </label>
      </div>
      {!ctx.shell.canOrganise && (
        <div className="xp-row">
          <strong>Team builder</strong>
          <button className="alt" onClick={() => set('Java, Design, SQL, Product')}>
            Hackathon
          </button>
          <button className="alt" onClick={() => set('Product, Design, Research, Pitching')}>
            Product pitch
          </button>
          <button className="alt" onClick={() => set('Analytics, SQL, Research')}>
            Data challenge
          </button>
          {needs && (
            <button className="alt" onClick={() => set('')}>
              Clear
            </button>
          )}
        </div>
      )}
      {!ctx.shell.canOrganise && <Squad data={data} needs={needs} people={candidates.map((c) => c.p)} />}
      {candidates.length ? (
        <div className="xp-grid">
          {candidates.map(({ p, adds, gives }) => (
            <article className="xp-box" key={p.id}>
              <div className="xp-row">
                <span className="xp-avatar">{p.name.charAt(0).toUpperCase()}</span>
                <h3>{p.name}</h3>
              </div>
              <p>{p.headline}</p>
              <Pills value={p.skills} />
              <Badges ctx={ctx} p={p} />
              {adds.length > 0 && <strong>They add · {adds.join(', ')}</strong>}
              {gives.length > 0 && <strong>You add · {gives.join(', ')}</strong>}
              <a href={personUrl(p.id)} className="xp-btn alt">
                {ctx.shell.canOrganise ? 'View & invite' : 'View profile'} <ArrowUpRight size={16} />
              </a>
            </article>
          ))}
        </div>
      ) : (
        <Empty>
          <UsersRound size={26} />
          <h3>{q ? 'No matching profiles' : 'No other public profiles yet'}</h3>
          <p>People appear here when they opt into the directory.</p>
          {ctx.shell.judgedActive && (
            <a className="xp-link" href="/teams">
              See existing hackathon teams
            </a>
          )}
        </Empty>
      )}
      {!ctx.shell.user && (
        <div className="xp-box">
          <Join title="Create a profile to start a conversation" />
        </div>
      )}
    </>
  );
}

function Conversation({ ctx, c }: { ctx: Context; c: Connection }) {
  const action = (verb: string) =>
    ctx.act(
      'connection',
      { id: c.id, action: verb },
      verb === 'Accept' ? '/explore/chat/' + c.id : '/explore/inbox',
    );
  return (
    <article className="xp-box">
      <div className="xp-row xp-between">
        <h3>{c.name}</h3>
        <b className="xp-status">
          {c.incoming ? 'Received' : 'Sent'} · {c.state}
        </b>
      </div>
      <p className="xp-prose">{c.intro}</p>
      <div className="xp-row">
        {c.state === 'Connected' && (
          <>
            <a className="xp-btn" href={'/explore/chat/' + c.id}>
              <MessageSquare size={16} />
              Open chat
            </a>
            <button
              className="alt"
              onClick={() => {
                if (confirm('Close this conversation? Neither person can message again.')) action('Close');
              }}
            >
              Close chat
            </button>
          </>
        )}
        {c.state === 'Pending' &&
          (c.incoming ? (
            <>
              <button onClick={() => action('Accept')}>Accept</button>
              <button className="alt" onClick={() => action('Close')}>
                Decline
              </button>
            </>
          ) : (
            <button className="alt" onClick={() => action('Cancel')}>
              Cancel request
            </button>
          ))}
        {ctx.data.people?.some((p) => p.id === c.other) && ctx.data.tab === 'inbox' && (
          <a className="xp-link" href={personUrl(c.other)}>
            Profile
          </a>
        )}
      </div>
    </article>
  );
}

export function Person({ ctx }: { ctx: Context }) {
  const { data } = ctx;
  const [invited, setInvited] = useState(false);
  const openings = data.listings.filter(
    (l) => l.managed && !l.closed && l.closesAt > data.now && (!l.seats || l.seats > l.booked),
  );
  const p = [...(data.people || []), data.profile].find((p) => p?.id === Number(data.key));
  if (!p?.discoverable)
    return (
      <Empty>
        This profile is private or unavailable.{' '}
        <a className="xp-link" href="/explore/people">
          Browse profiles
        </a>
      </Empty>
    );
  const c = data.connections?.find((c) => c.other === p.id);
  return (
    <>
      <Back href="/explore/people" label="Team up" />
      <div className="xp-split">
        <div className="xp-stack">
          <BioCard p={p} ctx={ctx} />
          {data.entries
            ?.filter((e) => e.author === p.id && e.shared)
            .map((e) => (
              <EntryCard ctx={ctx} entry={e} key={e.id} />
            ))}
        </div>
        <div className="xp-stack">
          {p.id === data.profile?.id ? (
            <a className="xp-btn" href="/explore/profile">
              Edit profile
            </a>
          ) : ctx.shell.canOrganise ? (
            <form
              className="xp-form xp-box"
              onSubmit={(e) => {
                e.preventDefault();
                ctx
                  .post('outreach', { member: p.id, listing: fields(e.currentTarget).listing })
                  .then(() => setInvited(true))
                  .catch(() => {});
              }}
            >
              <h2>Invite to apply</h2>
              {openings.length ? (
                <>
                  <label>
                    Open opportunity
                    <select name="listing" onChange={() => setInvited(false)}>
                      {openings.map((l) => (
                        <option value={l.id} key={l.id}>
                          {l.title}
                        </option>
                      ))}
                    </select>
                  </label>
                  <p>
                    Send a single inbox invitation. The participant decides whether to share an application.
                  </p>
                  {invited ? (
                    <strong role="status">Invitation sent</strong>
                  ) : (
                    <button disabled={ctx.busy}>Send invitation</button>
                  )}
                </>
              ) : (
                <a href="/explore/studio" className="xp-link">
                  Publish an opportunity first
                </a>
              )}
            </form>
          ) : c ? (
            <Conversation ctx={ctx} c={c} />
          ) : !data.profile ? (
            <div className="xp-box">
              <Join title="Use a participant account to connect" />
            </div>
          ) : !data.profile.discoverable ? (
            <div className="xp-box">
              <p>Enable your public profile to send a teammate request.</p>
              <a className="xp-link" href="/explore/profile">
                Edit profile
              </a>
            </div>
          ) : (
            <form
              className="xp-form xp-box"
              onSubmit={(e) => {
                e.preventDefault();
                ctx.act('invite', { peer: p.id, intro: fields(e.currentTarget).intro }, '/explore/inbox');
              }}
            >
              <h2>Invite to collaborate</h2>
              <label>
                Introduction
                <textarea
                  name="intro"
                  maxLength={500}
                  required
                  rows={4}
                  placeholder="What are you building together?"
                />
              </label>
              <p>Acceptance opens a private chat. Join an event team separately through registration.</p>
              <button disabled={ctx.busy}>
                Send request <Send size={15} />
              </button>
            </form>
          )}
          <div className="xp-row">
            <Share />
          </div>
        </div>
      </div>
    </>
  );
}

export function InboxView({ ctx }: { ctx: Context }) {
  const { data } = ctx;
  const [messages, update] = useState(data.messages || []);
  const [offline, setOffline] = useState(false);
  useEffect(() => {
    if (data.tab !== 'chat') return;
    const controller = new AbortController();
    const timer = setInterval(async () => {
      if (document.hidden) return;
      try {
        const r = await exploreRequest('/explore/conversations/' + data.key, { signal: controller.signal });
        if (!r.ok) throw Error();
        const next = await r.json();
        update(next);
        setOffline(false);
      } catch {
        if (!controller.signal.aborted) setOffline(true);
      }
    }, 5000);
    return () => {
      clearInterval(timer);
      controller.abort();
    };
  }, [data]);
  const notices = data.notices || [];
  const chats = data.connections?.filter((c) => c.state !== 'Closed') || [];
  if (data.tab === 'chat') {
    const c = chats.find((c) => c.id === Number(data.key) && c.state === 'Connected');
    if (!c)
      return (
        <Empty>
          Conversation unavailable.{' '}
          <a className="xp-link" href="/explore/inbox">
            Inbox
          </a>
        </Empty>
      );
    return (
      <>
        <Back href="/explore/inbox" label="Inbox" />
        <Heading title={c.name} sub="Private conversation · Latest 100 messages">
          <button className="alt" onClick={() => location.reload()}>
            Refresh chat
          </button>
        </Heading>
        <section className="xp-box xp-chat">
          <p>{c.intro}</p>
          {offline && <p role="status">Reconnecting… Check your session if this continues.</p>}
          {messages
            .slice()
            .reverse()
            .map((m) => (
              <div key={m.id} data-mine={m.mine}>
                <small>
                  {m.mine ? 'You' : c.name} · {stamp(m.sentAt)}
                </small>
                <p className="xp-prose">{m.body}</p>
              </div>
            ))}
          <form
            className="xp-form"
            onSubmit={(e) => {
              e.preventDefault();
              ctx.act('connection', { id: c.id, action: 'Message', text: fields(e.currentTarget).text });
            }}
          >
            <label>
              Message
              <textarea name="text" maxLength={1000} rows={3} required />
            </label>
            <button disabled={ctx.busy}>
              Send message <Send size={15} />
            </button>
          </form>
        </section>
      </>
    );
  }
  return (
    <>
      <Heading title="Inbox" sub="Application updates, bookings and teammate requests.">
        {notices.some((n) => !n.seen) && (
          <button className="alt" onClick={() => ctx.act('read', { through: notices[0].id })}>
            <Check size={15} />
            Mark all read
          </button>
        )}
      </Heading>
      <div className={data.profile ? 'xp-split' : 'xp-stack'}>
        <div className="xp-stack">
          <h2>Latest updates</h2>
          {notices.length ? (
            notices.map((n) => (
              <a className="xp-box xp-notice" href={n.destination} key={n.id}>
                <strong>
                  {!n.seen && '● '}
                  {n.body}
                </strong>
                <small>{stamp(n.createdAt)}</small>
              </a>
            ))
          ) : (
            <Empty>You’re all caught up.</Empty>
          )}
        </div>
        {data.profile && (
          <div className="xp-stack">
            <h2>Conversations</h2>
            {chats.length ? (
              chats.map((c) => <Conversation key={c.id} ctx={ctx} c={c} />)
            ) : (
              <Empty>
                <a href="/explore/people" className="xp-link">
                  Find a teammate
                </a>
              </Empty>
            )}
          </div>
        )}
      </div>
    </>
  );
}
