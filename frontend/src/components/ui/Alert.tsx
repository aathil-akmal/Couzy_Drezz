import type { ReactNode } from 'react';

type AlertTone = 'error' | 'success' | 'info';

interface AlertProps {
  tone?: AlertTone;
  children: ReactNode;
}

const tones: Record<AlertTone, string> = {
  error: 'border-blush bg-blush/40 text-ink',
  success: 'border-sage bg-sage/40 text-ink',
  info: 'border-line bg-white text-ink',
};

export function Alert({ tone = 'info', children }: AlertProps) {
  return (
    <div
      role={tone === 'error' ? 'alert' : 'status'}
      aria-live={tone === 'error' ? 'assertive' : 'polite'}
      className={`rounded-soft border px-4 py-3 text-sm leading-relaxed ${tones[tone]}`}
    >
      {children}
    </div>
  );
}
