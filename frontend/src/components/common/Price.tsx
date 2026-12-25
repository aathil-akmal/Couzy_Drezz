import { formatMoney } from '../../lib/formatters';

interface PriceProps {
  amount: string;
  currency?: string;
  prefix?: string;
  className?: string;
}

export function Price({
  amount,
  currency = 'LKR',
  prefix,
  className,
}: PriceProps) {
  return (
    <span className={className}>
      {prefix ? `${prefix} ` : ''}
      {formatMoney(amount, currency)}
    </span>
  );
}
