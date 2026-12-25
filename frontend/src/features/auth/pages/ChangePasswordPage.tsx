import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { changePassword } from '../api/auth';
import {
  changePasswordSchema,
  type ChangePasswordFormValues,
} from '../schemas';
import { applyServerFieldErrors } from '../formErrors';
import { useAuth } from '../session/authContext';

export function ChangePasswordPage() {
  const { establishSession } = useAuth();
  const [formError, setFormError] = useState<string | null>(null);
  const [changed, setChanged] = useState(false);

  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors },
  } = useForm<ChangePasswordFormValues>({
    resolver: zodResolver(changePasswordSchema),
    defaultValues: {
      currentPassword: '',
      newPassword: '',
      confirmNewPassword: '',
    },
    mode: 'onSubmit',
  });

  const change = useMutation({
    mutationFn: changePassword,
    onSuccess: (session) => {
      establishSession(session);
      reset();
      setChanged(true);
    },
    onError: (error) => {
      setChanged(false);
      const problem = problemFromError(error);
      const applied = applyServerFieldErrors(
        problem,
        ['currentPassword', 'newPassword'],
        setError,
      );
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    setChanged(false);
    change.mutate({
      currentPassword: values.currentPassword,
      newPassword: values.newPassword,
    });
  });

  const pending = change.isPending;

  return (
    <section
      aria-labelledby="change-password-heading"
      className="flex flex-col gap-5"
    >
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Account security
        </p>
        <h1
          id="change-password-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Change password
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Changing your password signs out every other device and keeps this
          device signed in.
        </p>
      </div>

      <div className="rounded-soft border border-line bg-white/90 px-5 py-6 shadow-sm sm:px-8 sm:py-8">
        <form
          noValidate
          onSubmit={onSubmit}
          className="flex flex-col gap-4"
          aria-describedby={formError ? 'password-form-error' : undefined}
        >
          {formError ? (
            <div id="password-form-error">
              <Alert tone="error">{formError}</Alert>
            </div>
          ) : null}
          {changed ? (
            <Alert tone="success">
              Your password has been changed. Other devices have been signed
              out.
            </Alert>
          ) : null}

          <TextField
            id="current-password"
            label="Current password"
            type="password"
            autoComplete="current-password"
            registration={register('currentPassword')}
            error={errors.currentPassword?.message}
          />
          <TextField
            id="new-password"
            label="New password"
            type="password"
            autoComplete="new-password"
            hint="At least 8 characters with a letter and a digit."
            registration={register('newPassword')}
            error={errors.newPassword?.message}
          />
          <TextField
            id="confirm-new-password"
            label="Confirm new password"
            type="password"
            autoComplete="new-password"
            registration={register('confirmNewPassword')}
            error={errors.confirmNewPassword?.message}
          />

          <button
            type="submit"
            disabled={pending}
            className="mt-1 inline-flex min-h-touch items-center justify-center self-start rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
          >
            {pending ? 'Updating password…' : 'Update password'}
          </button>
        </form>
      </div>
    </section>
  );
}

export default ChangePasswordPage;
