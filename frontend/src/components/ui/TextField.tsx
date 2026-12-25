import type { InputHTMLAttributes } from 'react';
import type { UseFormRegisterReturn } from 'react-hook-form';

interface TextFieldProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  'id' | 'name'
> {
  id: string;
  label: string;
  registration: UseFormRegisterReturn;
  error?: string;
  hint?: string;
}

export function TextField({
  id,
  label,
  registration,
  error,
  hint,
  className,
  ...inputProps
}: TextFieldProps) {
  const describedBy =
    [hint ? `${id}-hint` : null, error ? `${id}-error` : null]
      .filter(Boolean)
      .join(' ') || undefined;

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-ink">
        {label}
      </label>
      <input
        id={id}
        {...registration}
        {...inputProps}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy}
        className={`min-h-touch w-full rounded-soft border bg-white px-4 py-2.5 text-base text-ink placeholder:text-ink-subtle transition-colors focus-visible:border-ink disabled:cursor-not-allowed disabled:bg-offwhite ${
          error ? 'border-ink/70' : 'border-line'
        } ${className ?? ''}`}
      />
      {hint && !error ? (
        <p id={`${id}-hint`} className="text-xs text-ink-muted">
          {hint}
        </p>
      ) : null}
      {error ? (
        <p
          id={`${id}-error`}
          role="alert"
          className="rounded-soft bg-blush/45 px-2.5 py-1.5 text-sm font-medium text-ink"
        >
          {error}
        </p>
      ) : null}
    </div>
  );
}
