import { useEffect, useId, useLayoutEffect, useMemo, useRef, useState, type KeyboardEvent } from 'react';
import { createPortal } from 'react-dom';
import { animate, motion, useMotionValue, useReducedMotion, useTransform, type MotionValue, type PanInfo } from 'framer-motion';
import { CalendarDays, Check } from 'lucide-react';

const rowHeight = 38;
const monthFormat = new Intl.DateTimeFormat('en-IN', { month: 'long', timeZone: 'UTC' });
const dateFormat = new Intl.DateTimeFormat('en-IN', { dateStyle: 'full', timeZone: 'UTC' });
const months = Array.from({ length: 12 }, (_, index) => monthFormat.format(Date.UTC(2000, index, 1)));

function parts(value: string) {
  const [year, month, day] = value.split('-').map(Number);
  return { year, month, day };
}

function isoDate(year: number, month: number, day: number) {
  return `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
}

function WheelRow({ index, y, selected, children }: {
  index: number; y: MotionValue<number>; selected: boolean; children: string | number;
}) {
  const offset = useTransform(y, position => index + position / rowHeight);
  const rotateX = useTransform(offset, [-2, 0, 2], [43, 0, -43]);
  const opacity = useTransform(offset, [-2, 0, 2], [.24, 1, .24]);
  return <motion.div className="wheel-option" data-selected={selected} style={{ rotateX, opacity }}>
    {children}
  </motion.div>;
}

function WheelColumn({ label, options, index, onChange }: {
  label: string; options: (string | number)[]; index: number; onChange: (index: number) => void;
}) {
  const column = useRef<HTMLDivElement>(null);
  const lastScroll = useRef(-Infinity);
  const y = useMotionValue(-index * rowHeight);
  const reducedMotion = useReducedMotion();
  const lastIndex = options.length - 1;

  function snap(next: number) {
    const bounded = Math.min(lastIndex, Math.max(0, next));
    if (bounded !== index) onChange(bounded);
    else if (reducedMotion) y.set(-index * rowHeight);
    else animate(y, -index * rowHeight, { type: 'spring', stiffness: 400, damping: 38 });
  }

  useEffect(() => {
    if (reducedMotion) {
      y.jump(-index * rowHeight);
      return;
    }
    const animation = animate(y, -index * rowHeight, { type: 'spring', stiffness: 400, damping: 38 });
    return () => animation.stop();
  }, [index, reducedMotion, y]);

  useEffect(() => {
    const element = column.current;
    if (!element) return;
    function onWheel(event: WheelEvent) {
      if (event.ctrlKey || !event.deltaY) return;
      event.preventDefault();
      if (event.timeStamp - lastScroll.current < 70) return;
      lastScroll.current = event.timeStamp;
      onChange(Math.min(lastIndex, Math.max(0, index + Math.sign(event.deltaY))));
    }
    element.addEventListener('wheel', onWheel, { passive: false });
    return () => element.removeEventListener('wheel', onWheel);
  }, [index, lastIndex, onChange]);

  function onKeyDown(event: KeyboardEvent) {
    const targets: Record<string, number> = {
      ArrowUp: index - 1, ArrowDown: index + 1, PageUp: index - 5, PageDown: index + 5,
      Home: 0, End: lastIndex,
    };
    if (!Object.hasOwn(targets, event.key)) return;
    event.preventDefault();
    snap(targets[event.key]);
  }

  function onDragEnd(_: PointerEvent | MouseEvent | TouchEvent, info: PanInfo) {
    const projected = Math.round(-(y.get() + info.velocity.y * .08) / rowHeight);
    snap(Math.max(index - 8, Math.min(index + 8, projected)));
  }

  // Keep enough rows mounted around the selection to cover a full swipe.
  const first = Math.max(0, index - 12);
  const last = Math.min(lastIndex, index + 12);
  return <div className="wheel-column-group">
    <span aria-hidden="true">{label}</span>
    <div
      ref={column} className="wheel-column" tabIndex={0} role="spinbutton" aria-label={label}
      aria-valuemin={0} aria-valuemax={lastIndex} aria-valuenow={index} aria-valuetext={String(options[index])}
      onKeyDown={onKeyDown}
    >
      <motion.div
        className="wheel-track" style={{ y, paddingTop: (first + 2) * rowHeight }} aria-hidden="true" tabIndex={-1}
        drag="y" dragMomentum={false} dragElastic={0} onDragEnd={onDragEnd}
        dragConstraints={{ top: -Math.min(lastIndex, index + 8) * rowHeight, bottom: -Math.max(0, index - 8) * rowHeight }}
        onTap={event => {
          const target = (event.target as HTMLElement).closest<HTMLElement>('[data-wheel-index]');
          if (target) snap(Number(target.dataset.wheelIndex));
        }}
      >
        {options.slice(first, last + 1).map((option, offset) => <div key={option} data-wheel-index={first + offset}>
          <WheelRow index={first + offset} y={y} selected={index === first + offset}>{option}</WheelRow>
        </div>)}
      </motion.div>
    </div>
  </div>;
}

function DateWheelPicker({ value, min, onChange }: { value: string; min: string; onChange: (date: string) => void }) {
  const { year, month, day } = parts(value);
  const earliest = parts(min);
  const firstMonth = year === earliest.year ? earliest.month : 1;
  const firstDay = year === earliest.year && month === earliest.month ? earliest.day : 1;
  const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const years = useMemo(() => Array.from({ length: 10000 - earliest.year }, (_, index) => earliest.year + index), [earliest.year]);

  function changeDate(nextYear: number, nextMonth: number, nextDay: number) {
    const days = new Date(Date.UTC(nextYear, nextMonth, 0)).getUTCDate();
    const next = isoDate(nextYear, nextMonth, Math.min(nextDay, days));
    onChange(next < min ? min : next);
  }

  return <div className="date-wheel" role="group" aria-label="Date wheel">
    <WheelColumn label="Day" options={Array.from({ length: lastDay - firstDay + 1 }, (_, i) => firstDay + i)}
      index={day - firstDay} onChange={index => changeDate(year, month, firstDay + index)} />
    <WheelColumn label="Month" options={months.slice(firstMonth - 1)} index={month - firstMonth}
      onChange={index => changeDate(year, firstMonth + index, day)} />
    <WheelColumn label="Year" options={years} index={year - earliest.year}
      onChange={index => changeDate(years[index], month, day)} />
  </div>;
}

export function DateWheelField({ input, min }: { input: HTMLInputElement; min: string }) {
  const [draft, setDraft] = useState({ date: min, time: '09:00' });
  const [open, setOpen] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const time = useRef<HTMLInputElement>(null);
  const headingId = useId();
  const label = input.labels?.[0]?.textContent?.trim() || 'Date and time';

  useLayoutEffect(() => {
    if (input.value && input.value.slice(0, 10) < min) input.readOnly = true;
    input.min = `${min}T00:00`;
  }, [input, min]);

  function openPicker() {
    const [saved = '', savedTime] = input.value.split('T');
    const usableDate = saved >= min && saved.length === 10;
    setDraft({ date: usableDate ? saved : min, time: usableDate && savedTime ? savedTime : '09:00' });
    setOpen(true);
  }

  useEffect(() => {
    if (open && !dialog.current?.open) dialog.current?.showModal();
  }, [open]);

  function apply() {
    if (!time.current?.reportValidity()) return;
    save(`${draft.date}T${draft.time}`);
  }

  function save(value: string) {
    input.readOnly = false;
    input.value = value;
    input.dispatchEvent(new Event('input', { bubbles: true }));
    dialog.current?.close();
  }

  return <>
    <button ref={trigger} className="ui-icon-button date-wheel-trigger" type="button" aria-haspopup="dialog"
      aria-label={`Open date wheel for ${label}`} title="Open date wheel" onClick={openPicker}>
      <CalendarDays size={19} aria-hidden />
    </button>
    {createPortal(<dialog ref={dialog} className="date-dialog" aria-labelledby={headingId} onClose={() => {
      setOpen(false);
      trigger.current?.focus();
    }}>
      {open && <>
        <h2 id={headingId}>{label}</h2>
        <p className="date-preview" aria-live="polite">{dateFormat.format(new Date(`${draft.date}T00:00:00Z`))}</p>
        <DateWheelPicker min={min} value={draft.date} onChange={date => setDraft(current => ({ ...current, date }))} />
        <label className="field date-time">Time (IST)
          <input ref={time} type="time" required step={input.step || '60'} value={draft.time}
            onChange={event => setDraft(current => ({ ...current, time: event.target.value }))} />
        </label>
        <div className="date-dialog-actions">
          {!input.required && input.value && <button className="secondary date-clear" type="button" onClick={() => save('')}>Clear date</button>}
          <button className="secondary" type="button" onClick={() => dialog.current?.close()}>Cancel</button>
          <button type="button" onClick={apply}><Check size={16} aria-hidden /> Set date and time</button>
        </div>
      </>}
    </dialog>, document.body)}
  </>;
}
