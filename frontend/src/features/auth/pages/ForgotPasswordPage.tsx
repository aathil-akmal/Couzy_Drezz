import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { requestPasswordReset } from '../api/auth';
import {
  forgotPasswordSchema,
  type ForgotPasswordFormValues,
} from '../schemas';

export function ForgotPasswordPage() {
  const [submitted, setSubmitted] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<ForgotPasswordFormValues>({
    resolver: zodResolver(forgotPasswordSchema),
    defaultValues: { email: '' },
    mode: 'onSubmit',
  });

  const forgot = useMutation({
    mutationFn: requestPasswordReset,
    onSuccess: () => {
      setSubmitted(true);
    },
    onError: (error) => {
      setFormError(messageForProblem(problemFromError(error)));
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    forgot.mutate(values);
  });

  const pending = forgot.isPending;

  return (
    <section
      aria-labelledby="forgot-heading"
      className="mx-auto w-full max-w-md"
    >
      <div className="rounded-soft border border-line bg-white/90 px-5 py-7 shadow-sm sm:px-8 sm:py-9">
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Password help
        </p>
        <h1
          id="forgot-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Forgot your password?
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Enter your account email and we will send a reset link if it matches
          an account.
        </p>

        {submitted ? (
          <div className="mt-6 flex flex-col gap-4">
            <Alert tone="success">
              If an account exists for that email, a reset link is on its way.
              The link expires in 30 minutes.
            </Alert>
            <div className="flex flex-col gap-2 text-sm">
              <Link
                to="/login"
                className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
              >
                Back to sign in
              </Link>
              <button
                type="button"
                onClick={() => {
                  setSubmitted(false);
                  reset({ email: '' });
                }}
                className="inline-flex min-h-touch items-center self-start text-sm font-medium text-ink-muted underline decoration-line underline-offset-4 hover:text-ink"
              >
                Use a different email
              </button>
            </div>
          </div>
        ) : (
          <form
            noValidate
            onSubmit={onSubmit}
            className="mt-6 flex flex-col gap-4"
            aria-describedby={formError ? 'forgot-form-error' : undefined}
          >
            {formError ? (
              <div id="forgot-form-error">
                <Alert tone="error">{formError}</Alert>
              </div>
            ) : null}
            <TextField
              id="forgot-email"
              label="Email"
              type="email"
              autoComplete="email"
              inputMode="email"
              registration={register('email')}
              error={errors.email?.message}
            />
            <button
              type="submit"
              disabled={pending}
              className="mt-1 inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
            >
              {pending ? 'Sending…' : 'Send reset link'}
            </button>
            <Link
              to="/login"
              className="inline-flex min-h-touch items-center text-sm font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              Back to sign in
            </Link>
          </form>
        )}
      </div>
    </section>
  );
}

export default ForgotPasswordPage;
