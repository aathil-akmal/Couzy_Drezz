import { useEffect, type ReactNode } from 'react';
import { adminButtonSecondary } from './AdminFields';

interface AdminModalProps {
  titleId: string;
  title: string;
  onClose: () => void;
  children: ReactNode;
  closeDisabled?: boolean;
}

/** Accessible admin modal dialog shared by fulfilment and refund actions. */
export function AdminModal({
  titleId,
  title,
  onClose,
  children,
  closeDisabled = false,
}: AdminModalProps) {
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !closeDisabled) {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [closeDisabled, onClose]);

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center bg-ink/45 p-3 sm:items-center sm:p-6">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className="max-h-[90dvh] w-full max-w-xl overflow-y-auto rounded-soft border border-line bg-offwhite p-5 shadow-xl sm:p-6"
      >
        <div className="mb-4 flex items-start justify-between gap-3">
          <h2 id={titleId} className="font-display text-2xl font-medium">
            {title}
          </h2>
          <button
            type="button"
            onClick={onClose}
            disabled={closeDisabled}
            className={adminButtonSecondary}
          >
            Close
          </button>
        </div>
        {children}
      </div>
    </div>
  );
}

export default AdminModal;
