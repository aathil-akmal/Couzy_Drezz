import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation } from '@tanstack/react-query';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { loginAccount } from '../api/auth';
import { hasRole, ROLE_ADMIN } from '../model/types';
import { sanitizeReturnTo } from '../returnTo';
import { loginSchema, type LoginFormValues } from '../schemas';
import { applyServerFieldErrors } from '../formErrors';
import { useAuth } from '../session/authContext';

export function LoginPage() {
  const { establishSession } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<LoginFormValues>({
    resolver: zodResolver(loginSchema),
    defaultValues: { email: '', password: '' },
    mode: 'onSubmit',
  });

  const login = useMutation({
    mutationFn: loginAccount,
    onSuccess: (data) => {
      establishSession(data);
      const fallback = hasRole(data.user, ROLE_ADMIN)
        ? '/admin'
        : '/account/profile';
      const destination = sanitizeReturnTo(
        searchParams.get('returnTo'),
        fallback,
      );
      navigate(destination, { replace: true });
    },
    onError: (error) => {
      const problem = problemFromError(error);
      const applied = applyServerFieldErrors(
        problem,
        ['email', 'password'],
        setError,
      );
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    login.mutate(values);
  });

  const pending = login.isPending;
  const returnTo = searchParams.get('returnTo');
  const registerHref =
    returnTo && sanitizeReturnTo(returnTo, '/') !== '/'
      ? `/register?returnTo=${encodeURIComponent(sanitizeReturnTo(returnTo, '/'))}`
      : '/register';

  return (
    <section
      aria-labelledby="login-heading"
      className="mx-auto w-full max-w-md"
    >
      <div className="rounded-soft border border-line bg-white/90 px-5 py-7 shadow-sm sm:px-8 sm:py-9">
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Account
        </p>
        <h1
          id="login-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Welcome back
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Sign in to manage your profile and orders.
        </p>

        <form
          noValidate
          onSubmit={onSubmit}
          className="mt-6 flex flex-col gap-4"
          aria-describedby={formError ? 'login-form-error' : undefined}
        >
          {formError ? (
            <div id="login-form-error">
              <Alert tone="error">{formError}</Alert>
            </div>
          ) : null}

          <TextField
            id="login-email"
            label="Email"
            type="email"
            autoComplete="email"
            inputMode="email"
            registration={register('email')}
            error={errors.email?.message}
          />
          <TextField
            id="login-password"
            label="Password"
            type="password"
            autoComplete="current-password"
            registration={register('password')}
            error={errors.password?.message}
          />

          <button
            type="submit"
            disabled={pending}
            className="mt-1 inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
          >
            {pending ? 'Signing in…' : 'Sign in'}
          </button>
        </form>

        <div className="mt-5 flex flex-col gap-2 text-sm text-ink-muted">
          <Link
            to="/forgot-password"
            className="inline-flex min-h-touch items-center font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
          >
            Forgot your password?
          </Link>
          <p>
            New to Couzy Drezz?{' '}
            <Link
              to={registerHref}
              className="font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
            >
              Create an account
            </Link>
          </p>
        </div>
      </div>
    </section>
  );
}

export default LoginPage;
