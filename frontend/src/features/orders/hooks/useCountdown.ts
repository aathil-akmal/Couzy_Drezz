import { useEffect, useState } from 'react';

/** Seconds remaining until an ISO-8601 instant, refreshed every second. */
export function useCountdown(targetIso: string | null): number | null {
  const [now, setNow] = useState(() => Date.now());

  useEffect(() => {
    if (!targetIso) {
      return;
    }
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, [targetIso]);

  if (!targetIso) {
    return null;
  }
  return Math.max(0, Math.floor((new Date(targetIso).getTime() - now) / 1000));
}

export function formatCountdown(totalSeconds: number): string {
  const minutes = Math.floor(totalSeconds / 60);
  const seconds = totalSeconds % 60;
  return `${minutes}:${String(seconds).padStart(2, '0')}`;
}
