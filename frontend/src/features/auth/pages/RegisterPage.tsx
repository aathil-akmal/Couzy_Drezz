import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation } from '@tanstack/react-query';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { registerAccount } from '../api/auth';
import { hasRole, ROLE_ADMIN } from '../model/types';
import { sanitizeReturnTo } from '../returnTo';
import { registerSchema, type RegisterFormValues } from '../schemas';
import { applyServerFieldErrors } from '../formErrors';
import { useAuth } from '../session/authContext';

export function RegisterPage() {
  const { establishSession } = useAuth();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const [formError, setFormError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<RegisterFormValues>({
    resolver: zodResolver(registerSchema),
    defaultValues: {
      firstName: '',
      lastName: '',
      email: '',
      phone: '',
      password: '',
    },
    mode: 'onSubmit',
  });

  const createAccount = useMutation({
    mutationFn: registerAccount,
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
        ['firstName', 'lastName', 'email', 'phone', 'password'],
        setError,
      );
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    createAccount.mutate(values);
  });

  const pending = createAccount.isPending;
  const returnTo = searchParams.get('returnTo');
  const loginHref =
    returnTo && sanitizeReturnTo(returnTo, '/') !== '/'
      ? `/login?returnTo=${encodeURIComponent(sanitizeReturnTo(returnTo, '/'))}`
      : '/login';

  return (
    <section
      aria-labelledby="register-heading"
      className="mx-auto w-full max-w-md"
    >
      <div className="rounded-soft border border-line bg-white/90 px-5 py-7 shadow-sm sm:px-8 sm:py-9">
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Account
        </p>
        <h1
          id="register-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Create your account
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Save your details and keep track of your Couzy Drezz orders.
        </p>

        <form
          noValidate
          onSubmit={onSubmit}
          className="mt-6 flex flex-col gap-4"
          aria-describedby={formError ? 'register-form-error' : undefined}
        >
          {formError ? (
            <div id="register-form-error">
              <Alert tone="error">{formError}</Alert>
            </div>
          ) : null}

          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              id="register-first-name"
              label="First name"
              autoComplete="given-name"
              registration={register('firstName')}
              error={errors.firstName?.message}
            />
            <TextField
              id="register-last-name"
              label="Last name"
              autoComplete="family-name"
              registration={register('lastName')}
              error={errors.lastName?.message}
            />
          </div>
          <TextField
            id="register-email"
            label="Email"
            type="email"
            autoComplete="email"
            inputMode="email"
            registration={register('email')}
            error={errors.email?.message}
          />
          <TextField
            id="register-phone"
            label="Phone (optional)"
            type="tel"
            autoComplete="tel"
            inputMode="tel"
            hint="Sri Lankan mobile, for example 0712345678 or +94712345678."
            registration={register('phone')}
            error={errors.phone?.message}
          />
          <TextField
            id="register-password"
            label="Password"
            type="password"
            autoComplete="new-password"
            hint="At least 8 characters with a letter and a digit."
            registration={register('password')}
            error={errors.password?.message}
          />

          <button
            type="submit"
            disabled={pending}
            className="mt-1 inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
          >
            {pending ? 'Creating account…' : 'Create account'}
          </button>
        </form>

        <p className="mt-5 text-sm text-ink-muted">
          Already have an account?{' '}
          <Link
            to={loginHref}
            className="font-medium text-ink underline decoration-line underline-offset-4 hover:decoration-ink"
          >
            Sign in
          </Link>
        </p>
      </div>
    </section>
  );
}

export default RegisterPage;
