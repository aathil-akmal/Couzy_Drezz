import type {
  InputHTMLAttributes,
  ReactNode,
  SelectHTMLAttributes,
  TextareaHTMLAttributes,
} from 'react';

const controlClass =
  'min-h-touch w-full rounded-soft border bg-white px-3.5 py-2 text-sm text-ink placeholder:text-ink-subtle transition-colors focus-visible:border-ink disabled:cursor-not-allowed disabled:bg-offwhite';

function describedBy(
  id: string,
  hint: string | undefined,
  error: string | undefined,
): string | undefined {
  return (
    [hint ? `${id}-hint` : null, error ? `${id}-error` : null]
      .filter(Boolean)
      .join(' ') || undefined
  );
}

function FieldMessage({
  id,
  hint,
  error,
}: {
  id: string;
  hint?: string;
  error?: string;
}) {
  return (
    <>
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
    </>
  );
}

interface AdminInputFieldProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  'id'
> {
  id: string;
  label: string;
  error?: string;
  hint?: string;
}

export function AdminInputField({
  id,
  label,
  error,
  hint,
  className,
  ...inputProps
}: AdminInputFieldProps) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-ink">
        {label}
      </label>
      <input
        id={id}
        {...inputProps}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(id, hint, error)}
        className={`${controlClass} ${error ? 'border-ink/70' : 'border-line'} ${className ?? ''}`}
      />
      <FieldMessage id={id} hint={hint} error={error} />
    </div>
  );
}

interface AdminTextAreaFieldProps extends Omit<
  TextareaHTMLAttributes<HTMLTextAreaElement>,
  'id'
> {
  id: string;
  label: string;
  error?: string;
  hint?: string;
}

export function AdminTextAreaField({
  id,
  label,
  error,
  hint,
  className,
  ...props
}: AdminTextAreaFieldProps) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-ink">
        {label}
      </label>
      <textarea
        id={id}
        {...props}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(id, hint, error)}
        className={`${controlClass} min-h-24 ${error ? 'border-ink/70' : 'border-line'} ${className ?? ''}`}
      />
      <FieldMessage id={id} hint={hint} error={error} />
    </div>
  );
}

interface AdminSelectFieldProps extends Omit<
  SelectHTMLAttributes<HTMLSelectElement>,
  'id'
> {
  id: string;
  label: string;
  error?: string;
  hint?: string;
  children: ReactNode;
}

export function AdminSelectField({
  id,
  label,
  error,
  hint,
  children,
  className,
  ...props
}: AdminSelectFieldProps) {
  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-medium text-ink">
        {label}
      </label>
      <select
        id={id}
        {...props}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(id, hint, error)}
        className={`${controlClass} ${error ? 'border-ink/70' : 'border-line'} ${className ?? ''}`}
      >
        {children}
      </select>
      <FieldMessage id={id} hint={hint} error={error} />
    </div>
  );
}

interface AdminCheckboxFieldProps extends Omit<
  InputHTMLAttributes<HTMLInputElement>,
  'id' | 'type'
> {
  id: string;
  label: string;
}

export function AdminCheckboxField({
  id,
  label,
  className,
  ...props
}: AdminCheckboxFieldProps) {
  return (
    <label
      htmlFor={id}
      className="inline-flex min-h-touch cursor-pointer items-center gap-2 text-sm text-ink"
    >
      <input
        id={id}
        type="checkbox"
        {...props}
        className={`size-4 rounded border-line accent-ink ${className ?? ''}`}
      />
      {label}
    </label>
  );
}

export const adminButtonPrimary =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white transition-colors hover:bg-ink/90 disabled:cursor-not-allowed disabled:opacity-60';

export const adminButtonSecondary =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-offwhite disabled:cursor-not-allowed disabled:opacity-60';

export const adminButtonDanger =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-ink/30 bg-white px-4 text-sm font-medium text-ink transition-colors hover:bg-blush/40 disabled:cursor-not-allowed disabled:opacity-60';
