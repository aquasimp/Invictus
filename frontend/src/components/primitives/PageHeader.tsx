import type { ReactNode } from 'react';
import { ArrowLeft } from 'lucide-react';
import { cn } from '@/app/data';

export interface PageHeaderProps {
  title: string;
  subtitle?: string | null;
  back?: { label: string; href: string };
  badges?: ReactNode;
  actions?: ReactNode;
  className?: string;
}

export function PageHeader({ title, subtitle, back, badges, actions, className }: PageHeaderProps) {
  return (
    <div className={cn('iv-page-header', className)}>
      <div className="iv-page-header-copy">
        {back && (
          <a className="iv-back-link" href={back.href}>
            <ArrowLeft size={15} aria-hidden />
            <span>{back.label}</span>
          </a>
        )}
        <div className="iv-page-title-row">
          <h1>{title}</h1>
          {badges && <div className="iv-page-badges">{badges}</div>}
        </div>
        {subtitle && <p className="iv-page-subtitle">{subtitle}</p>}
      </div>
      {actions && <div className="iv-page-actions">{actions}</div>}
    </div>
  );
}
