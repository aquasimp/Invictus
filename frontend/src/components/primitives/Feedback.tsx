import type { ReactNode } from 'react';
import { cn } from '@/app/data';

export function EmptyState({
  icon,
  title,
  description,
  action,
  compact = false,
  className,
}: {
  icon?: ReactNode;
  title: string;
  description?: string;
  action?: ReactNode;
  compact?: boolean;
  className?: string;
}) {
  return (
    <div className={cn('iv-empty', compact && 'iv-empty-compact', className)}>
      {icon && <div className="iv-empty-icon" aria-hidden>{icon}</div>}
      <strong>{title}</strong>
      {description && <p>{description}</p>}
      {action && <div className="iv-empty-action">{action}</div>}
    </div>
  );
}

export function AlertBanner({
  tone = 'info',
  icon,
  children,
  className,
}: {
  tone?: 'success' | 'info' | 'warn' | 'danger';
  icon?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  const role = tone === 'danger' || tone === 'warn' ? 'alert' : 'status';
  return (
    <div className={cn('iv-alert', `iv-alert-${tone}`, className)} role={role}>
      {icon && <span className="iv-alert-icon" aria-hidden>{icon}</span>}
      <div className="iv-alert-body">{children}</div>
    </div>
  );
}

export function ActionBar({
  children,
  align = 'start',
  className,
}: {
  children: ReactNode;
  align?: 'start' | 'end' | 'between';
  className?: string;
}) {
  return <div className={cn('iv-action-bar', `iv-action-bar-${align}`, className)}>{children}</div>;
}

export function SectionCard({
  title,
  subtitle,
  action,
  badge,
  children,
  className,
  id,
}: {
  title?: string;
  subtitle?: string;
  action?: ReactNode;
  badge?: ReactNode;
  children: ReactNode;
  className?: string;
  id?: string;
}) {
  return (
    <section className={cn('panel', className)} id={id}>
      {(title || action || badge) && (
        <div className="panel-head">
          <div>
            {title && <h2>{title}</h2>}
            {subtitle && <small>{subtitle}</small>}
          </div>
          {(badge || action) && (
            <div className="actions">
              {badge}
              {action}
            </div>
          )}
        </div>
      )}
      {children}
    </section>
  );
}
