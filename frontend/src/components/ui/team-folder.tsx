import { useLayoutEffect, useState } from 'react';
import { motion, useMotionValue, useReducedMotion, useSpring } from 'framer-motion';
import { UserRound } from 'lucide-react';

const spring = { stiffness: 300, damping: 26, mass: 0.8 };

export function TeamFolder({ host, members, open }: {
  host: HTMLElement;
  members: number;
  open: boolean;
}) {
  const reduced = useReducedMotion();
  const [active, setActive] = useState(false);
  const x = useMotionValue(0);
  const y = useMotionValue(0);
  const rotateY = useSpring(x, spring);
  const rotateX = useSpring(y, spring);
  const expanded = open || active;
  const count = Math.min(4, members);

  useLayoutEffect(() => {
    const target = host.closest<HTMLElement>('.team-folder-link') ?? host;
    const enter = () => setActive(true);
    if (target.matches(':focus-within, :hover')) enter();
    const leave = (event: Event) => {
      setActive(event.type === 'blur' ? target.matches(':hover') : target.matches(':focus-within'));
      x.set(0);
      y.set(0);
    };
    const move = (event: PointerEvent) => {
      if (reduced || event.pointerType === 'touch') return;
      const rect = target.getBoundingClientRect();
      x.set(((event.clientX - rect.left) / rect.width - .5) * 18);
      y.set((.5 - (event.clientY - rect.top) / rect.height) * 12);
    };
    target.addEventListener('focus', enter);
    target.addEventListener('blur', leave);
    target.addEventListener('pointerenter', enter);
    target.addEventListener('pointerleave', leave);
    target.addEventListener('pointercancel', leave);
    target.addEventListener('pointermove', move);
    return () => {
      target.removeEventListener('focus', enter);
      target.removeEventListener('blur', leave);
      target.removeEventListener('pointerenter', enter);
      target.removeEventListener('pointerleave', leave);
      target.removeEventListener('pointercancel', leave);
      target.removeEventListener('pointermove', move);
    };
  }, [host, reduced, x, y]);

  return <motion.span className="folder-stack" data-expanded={expanded}
    style={reduced ? {} : { rotateX, rotateY }}
    initial={false} animate={{ y: active && !reduced ? -5 : 0 }} transition={spring}>
    <span className="team-folder-back" />
    {Array.from({ length: count }, (_, i) => {
      const offset = i - (count - 1) / 2;
      return <motion.span key={i} className="folder-document" initial={false}
        animate={{
          x: offset * (expanded ? 16 : 5) + '%',
          y: expanded ? (-25 + Math.abs(offset) * 5) + '%' : '0%',
          rotate: offset * (expanded ? 10 : 4),
        }}
        transition={reduced ? { duration: 0 } : { ...spring, delay: i * .035 }}>
        <UserRound size={16} /><b>{String(i + 1).padStart(2, '0')}</b>
      </motion.span>;
    })}
    <motion.span className="team-folder-pocket" initial={false}
      animate={{ rotateX: expanded ? -26 : 0 }}
      transition={reduced ? { duration: 0 } : spring} />
  </motion.span>;
}
