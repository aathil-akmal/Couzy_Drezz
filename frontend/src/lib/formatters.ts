const dateTimeFormatter = new Intl.DateTimeFormat('en-LK', {
  dateStyle: 'medium',
  timeStyle: 'short',
  timeZone: 'Asia/Colombo',
});

/** Formats an ISO-8601 UTC timestamp for display in Sri Lanka local time. */
export function formatDateTime(isoUtc: string): string {
  return dateTimeFormatter.format(new Date(isoUtc));
}

/**
 * Formats a decimal money string without floating-point arithmetic so the
 * API's exact DECIMAL(12,2) values are preserved. Example: "8900.00" with
 * currency "LKR" renders "LKR 8,900.00".
 */
export function formatMoney(amount: string | number, currency = 'LKR'): string {
  const raw = typeof amount === 'number' ? amount.toFixed(2) : amount.trim();
  const match = /^(-?)(\d+)(?:\.(\d+))?$/.exec(raw);
  if (!match) {
    return `${currency} ${raw}`;
  }
  const sign = match[1] ?? '';
  const whole = match[2] ?? '0';
  const fraction = `${match[3] ?? ''}00`.slice(0, 2);
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
  return `${sign}${currency} ${grouped}.${fraction}`;
}
