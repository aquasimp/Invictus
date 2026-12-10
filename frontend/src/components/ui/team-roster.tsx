import { useState } from 'react';
import { Link2, UserRound, UserRoundPlus } from 'lucide-react';

export function TeamRoster({ members, capacity, canShare }: { members: number; capacity: number; canShare: boolean }) {
  const [message, setMessage] = useState('');

  async function copyTeam() {
    try {
      await navigator.clipboard.writeText(window.location.href);
      setMessage('Team link copied.');
    } catch {
      setMessage('Copy this page’s address to share your team.');
    }
  }

  return <div className="roster-capacity">
    <div className="roster-seats" aria-hidden="true">
      {Array.from({ length: capacity }, (_, seat) => (
        <span key={seat} data-filled={seat < members}>
          {seat < members ? <UserRound size={15} /> : <UserRoundPlus size={15} />}
        </span>
      ))}
    </div>
    <strong>{members} of {capacity} places filled</strong>
    {canShare && <>
      <button className="secondary btn-sm roster-share" type="button" onClick={copyTeam}>
        <Link2 size={15} aria-hidden /> Copy team link
      </button>
      <span className="roster-share-status" role="status">{message}</span>
    </>}
  </div>;
}
