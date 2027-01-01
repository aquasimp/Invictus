import type { ReactNode } from 'react';
import { cn } from '@/app/data';

export type BadgeTone = 'neutral' | 'accent' | 'good' | 'warn' | 'danger' | 'mono';

export interface StatusBadgeProps {
  tone?: BadgeTone;
  icon?: ReactNode;
  children: ReactNode;
  className?: string;
}

export function StatusBadge({ tone = 'neutral', icon, children, className }: StatusBadgeProps) {
  const toneClass =
    tone === 'accent' ? 'pill-accent'
    : tone === 'good' ? 'pill-good'
    : tone === 'warn' ? 'pill-warn'
    : tone === 'danger' ? 'pill-danger'
    : tone === 'mono' ? 'pill-mono'
    : '';
  return (
    <span className={cn('pill', toneClass, className)}>
      {icon}
      {children}
    </span>
  );
}

export function ScreeningBadge({ status }: { status: string }) {
  const label =
    status === 'APPROVED' ? 'Shortlisted / Approved'
    : status === 'PENDING_REVIEW' ? 'Pending review'
    : status === 'WAITLISTED' ? 'Waitlisted'
    : status === 'REJECTED' ? 'Not selected'
    : status;
  const tone: BadgeTone =
    status === 'APPROVED' ? 'good'
    : status === 'PENDING_REVIEW' ? 'warn'
    : status === 'REJECTED' ? 'danger'
    : 'accent';
  return <StatusBadge tone={tone}>{label}</StatusBadge>;
}
