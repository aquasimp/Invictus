import { useEffect, useId, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AlertTriangle, X } from 'lucide-react';
import { cn } from '@/app/data';

export interface ConfirmDialogProps {
  triggerLabel: string;
  triggerClassName?: string;
  title: string;
  description: string;
  action: string;
  csrf: string;
  confirmLabel: string;
  cancelLabel?: string;
  expectedText?: string;
  inputLabel?: string;
  tone?: 'danger' | 'primary';
  hiddenFields?: Record<string, string>;
}

/**
 * Accessible native <dialog> confirmation modal that preserves real POST form
 * contracts and CSRF protection while separating destructive actions visually.
 */
export function ConfirmDialog({
  triggerLabel,
  triggerClassName,
  title,
  description,
  action,
  csrf,
  confirmLabel,
  cancelLabel = 'Cancel',
  expectedText,
  inputLabel,
  tone = 'danger',
  hiddenFields,
}: ConfirmDialogProps) {
  const [open, setOpen] = useState(false);
  const [typed, setTyped] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const headingId = useId();
  const descId = useId();

  useEffect(() => {
    const el = dialog.current;
    if (!el) return;
    if (open && !el.open) {
      el.showModal();
    } else if (!open && el.open) {
      el.close();
    }
  }, [open]);

  const canConfirm = !expectedText || typed === expectedText;

  return (
    <>
      <button
        ref={trigger}
        type="button"
        className={cn(tone === 'danger' ? 'iv-btn-danger-outline' : 'secondary', triggerClassName)}
        onClick={() => {
          setTyped('');
          setSubmitting(false);
          setOpen(true);
        }}
      >
        {triggerLabel}
      </button>
      {createPortal(
        <dialog
          ref={dialog}
          className="iv-dialog"
          aria-labelledby={headingId}
          aria-describedby={descId}
          onClick={e => {
            if (e.target === dialog.current) setOpen(false);
          }}
          onClose={() => {
            setOpen(false);
            trigger.current?.focus();
          }}
        >
          {open && (
            <div className="iv-dialog-inner">
              <div className="iv-dialog-head">
                <div className={cn('iv-dialog-icon', tone === 'danger' && 'is-danger')} aria-hidden>
                  <AlertTriangle size={20} />
                </div>
                <div className="iv-dialog-title">
                  <h2 id={headingId}>{title}</h2>
                </div>
                <button
                  type="button"
                  className="ui-icon-button iv-dialog-close"
                  aria-label="Close dialog"
                  onClick={() => setOpen(false)}
                >
                  <X size={16} aria-hidden />
                </button>
              </div>
              <p id={descId} className="iv-dialog-desc">{description}</p>
              <form
                id={`${headingId}-form`}
                method="post"
                action={action}
                className="form iv-dialog-form"
                onSubmit={() => setSubmitting(true)}
              >
                <input type="hidden" name="_csrf" value={csrf} />
                {hiddenFields &&
                  Object.entries(hiddenFields).map(([k, v]) => (
                    <input key={k} type="hidden" name={k} value={v} />
                  ))}
                {expectedText && (
                  <label className="field">
                    {inputLabel ?? `Type "${expectedText}" to confirm`}
                    <input
                      name="confirmation"
                      required
                      autoComplete="off"
                      placeholder={expectedText}
                      value={typed}
                      onChange={e => setTyped(e.target.value)}
                      autoFocus
                    />
                  </label>
                )}
                <div className="iv-dialog-actions">
                  <button
                    type="submit"
                    className={tone === 'danger' ? 'btn-danger' : ''}
                    disabled={!canConfirm || submitting}
                    aria-busy={submitting || undefined}
                  >
                    {confirmLabel}
                  </button>
                </div>
              </form>
              <button
                type="button"
                className="secondary iv-dialog-cancel"
                onClick={() => setOpen(false)}
                disabled={submitting}
              >
                {cancelLabel}
              </button>
            </div>
          )}
        </dialog>,
        document.body,
      )}
    </>
  );
}
