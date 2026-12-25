import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation } from '@tanstack/react-query';
import {
  Link,
  useLocation,
  useNavigate,
  useSearchParams,
} from 'react-router-dom';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { resetPassword } from '../api/auth';
import { resetPasswordSchema, type ResetPasswordFormValues } from '../schemas';
import { applyServerFieldErrors } from '../formErrors';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const [token] = useState<string | null>(() => searchParams.get('token'));
  const [completed, setCompleted] = useState(false);
  const [tokenError, setTokenError] = useState<string | null>(null);
  const [formError, setFormError] = useState<string | null>(null);

  useEffect(() => {
    if (!searchParams.has('token')) {
      return;
    }
    const nextSearchParams = new URLSearchParams(searchParams);
    nextSearchParams.delete('token');
    const query = nextSearchParams.toString();
    // Keep the token in component state only; replace the history entry so it
    // disappears from the address bar without adding a back-button entry.
    navigate(
      {
        pathname: location.pathname,
        search: query ? `?${query}` : '',
        hash: location.hash,
      },
      { replace: true, state: location.state },
    );
  }, [
    location.hash,
    location.pathname,
    location.state,
    navigate,
    searchParams,
  ]);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ResetPasswordFormValues>({
    resolver: zodResolver(resetPasswordSchema),
    defaultValues: { newPassword: '', confirmNewPassword: '' },
    mode: 'onSubmit',
  });

  const reset = useMutation({
    mutationFn: (newPassword: string) => {
      if (!token) {
        return Promise.reject(new Error('Missing reset token'));
      }
      return resetPassword({ token, newPassword });
    },
    onSuccess: () => {
      setCompleted(true);
    },
    onError: (error) => {
      const problem = problemFromError(error);
      if (problem?.code === 'INVALID_RESET_TOKEN') {
        setTokenError(messageForProblem(problem));
        return;
      }
      const applied = applyServerFieldErrors(
        problem,
        ['newPassword'],
        setError,
      );
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    setTokenError(null);
    reset.mutate(values.newPassword);
  });

  const pending = reset.isPending;

  return (
    <section
      aria-labelledby="reset-heading"
      className="mx-auto w-full max-w-md"
    >
      <div className="rounded-soft border border-line bg-white/90 px-5 py-7 shadow-sm sm:px-8 sm:py-9">
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Password reset
        </p>
        <h1
          id="reset-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Choose a new password
        </h1>

        {completed ? (
          <div className="mt-6 flex flex-col gap-4">
            <Alert tone="success">
              Your password has been updated and every existing session has been
              signed out. Sign in with your new password.
            </Alert>
            <Link
              to="/login"
              className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white"
            >
              Go to sign in
            </Link>
          </div>
        ) : !token ? (
          <div className="mt-6 flex flex-col gap-4">
            <Alert tone="error">
              This reset link is missing its token. Request a new link to
              continue.
            </Alert>
            <Link
              to="/forgot-password"
              className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              Request a new reset link
            </Link>
          </div>
        ) : tokenError ? (
          <div className="mt-6 flex flex-col gap-4">
            <Alert tone="error">{tokenError}</Alert>
            <Link
              to="/forgot-password"
              className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              Request a new reset link
            </Link>
          </div>
        ) : (
          <form
            noValidate
            onSubmit={onSubmit}
            className="mt-6 flex flex-col gap-4"
            aria-describedby={formError ? 'reset-form-error' : undefined}
          >
            <p className="text-sm text-ink-muted">
              Use at least 8 characters with a letter and a digit.
            </p>
            {formError ? (
              <div id="reset-form-error">
                <Alert tone="error">{formError}</Alert>
              </div>
            ) : null}
            <TextField
              id="reset-new-password"
              label="New password"
              type="password"
              autoComplete="new-password"
              registration={register('newPassword')}
              error={errors.newPassword?.message}
            />
            <TextField
              id="reset-confirm-password"
              label="Confirm new password"
              type="password"
              autoComplete="new-password"
              registration={register('confirmNewPassword')}
              error={errors.confirmNewPassword?.message}
            />
            <button
              type="submit"
              disabled={pending}
              className="mt-1 inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
            >
              {pending ? 'Updating password…' : 'Update password'}
            </button>
            <Link
              to="/forgot-password"
              className="inline-flex min-h-touch items-center text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              Request a new link
            </Link>
          </form>
        )}
      </div>
    </section>
  );
}

export default ResetPasswordPage;
