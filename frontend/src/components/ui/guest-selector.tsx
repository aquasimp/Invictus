import { useLayoutEffect, useState } from 'react';
import { AnimatePresence, motion, useReducedMotion } from 'framer-motion';
import { Minus, Plus, UserRound, UsersRound } from 'lucide-react';

export function TeammateSelector({ field }: { field: HTMLSelectElement }) {
  const [teammates, setTeammates] = useState(Number(field.value));
  const reducedMotion = useReducedMotion();
  const places = Array.from(field.options, option => Number(option.value));
  const min = places[0];
  const max = Number(field.options[field.options.length - 1].value);

  useLayoutEffect(() => {
    field.hidden = true;
  }, [field]);

  function changeCount(count: number) {
    field.value = String(count);
    setTeammates(count);
    field.dispatchEvent(new Event('input', { bubbles: true }));
  }

  return <div className="teammate-selector" role="group" aria-label="Choose how many teammates can join">
    <div className="teammate-selector-top">
      <span className="teammate-label"><UsersRound size={16} aria-hidden /> Team size</span>
      <span className="team-size-caption" aria-live="polite">
        {teammates === 0 ? 'Solo registration' : `${teammates + 1} places including you`}
      </span>
    </div>
    <div className="teammate-avatars" aria-hidden="true">
      <AnimatePresence initial={false}>
        {Array.from({ length: teammates + 1 }, (_, index) => (
          <motion.div className="teammate-avatar" key={index} data-seat={index}
            initial={reducedMotion ? false : { opacity: 0, x: -14, scale: .88 }}
            animate={{ opacity: 1, x: 0, scale: 1 }}
            exit={reducedMotion ? { opacity: 0 } : { opacity: 0, x: 13, scale: .88 }}
            transition={{ duration: reducedMotion ? 0 : .23, ease: 'easeOut' }}>
            <UserRound size={23} strokeWidth={1.45} />
          </motion.div>
        ))}
      </AnimatePresence>
    </div>
    <div className="teammate-controls">
      <div>
        <strong>Teammate places</strong>
        <small>Teammates join through your team link.</small>
      </div>
      <div className="teammate-stepper">
        <button className="ui-icon-button" type="button" aria-label="Remove a teammate place"
          disabled={teammates === min} onClick={() => changeCount(places[places.indexOf(teammates) - 1])}><Minus size={16} aria-hidden /></button>
        <output aria-label="Teammate places">{teammates}</output>
        <button className="ui-icon-button" type="button" aria-label="Add a teammate place"
          disabled={teammates === max} onClick={() => changeCount(places[places.indexOf(teammates) + 1])}><Plus size={16} aria-hidden /></button>
      </div>
    </div>
  </div>;
}
