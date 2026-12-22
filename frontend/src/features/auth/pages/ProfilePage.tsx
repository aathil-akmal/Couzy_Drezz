import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { zodResolver } from '../../../lib/zodResolver';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { formatDateTime } from '../../../lib/formatters';
import { queryKeys } from '../../../lib/queryKeys';
import { fetchProfile, updateProfile } from '../api/auth';
import { profileSchema, type ProfileFormValues } from '../schemas';
import { applyServerFieldErrors } from '../formErrors';

function profileValues(profile: {
  firstName: string;
  lastName: string;
  phone: string | null;
}): ProfileFormValues {
  return {
    firstName: profile.firstName,
    lastName: profile.lastName,
    phone: profile.phone ?? '',
  };
}

export function ProfilePage() {
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const [saved, setSaved] = useState(false);

  const profile = useQuery({
    queryKey: queryKeys.accountProfile,
    queryFn: ({ signal }) => fetchProfile(signal),
  });

  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isDirty },
  } = useForm<ProfileFormValues>({
    resolver: zodResolver(profileSchema),
    defaultValues: { firstName: '', lastName: '', phone: '' },
    mode: 'onSubmit',
  });

  const profileData = profile.data;
  useEffect(() => {
    if (profileData) {
      reset(profileValues(profileData));
    }
  }, [profileData, reset]);

  const update = useMutation({
    mutationFn: updateProfile,
    onSuccess: (updated) => {
      queryClient.setQueryData(queryKeys.accountProfile, updated);
      reset(profileValues(updated));
      setSaved(true);
    },
    onError: (error) => {
      setSaved(false);
      const problem = problemFromError(error);
      const applied = applyServerFieldErrors(
        problem,
        ['firstName', 'lastName', 'phone'],
        setError,
      );
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    },
  });

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    setSaved(false);
    update.mutate({
      firstName: values.firstName,
      lastName: values.lastName,
      phone: values.phone ?? '',
    });
  });

  const pending = update.isPending;

  return (
    <section aria-labelledby="profile-heading" className="flex flex-col gap-5">
      <div>
        <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
          Account
        </p>
        <h1
          id="profile-heading"
          className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
        >
          Your profile
        </h1>
        <p className="mt-2 text-sm text-ink-muted">
          Keep your contact details up to date for future orders.
        </p>
      </div>

      {profile.isPending ? (
        <div
          role="status"
          aria-live="polite"
          className="rounded-soft border border-line bg-white/90 px-5 py-6 text-sm text-ink-muted shadow-sm"
        >
          Loading your profile…
        </div>
      ) : profile.isError ? (
        <div className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 px-5 py-6 shadow-sm">
          <Alert tone="error">We couldn’t load your profile.</Alert>
          <button
            type="button"
            onClick={() => void profile.refetch()}
            disabled={profile.isFetching}
            className="inline-flex min-h-touch items-center justify-center self-start rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
          >
            {profile.isFetching ? 'Retrying…' : 'Try again'}
          </button>
        </div>
      ) : profileData ? (
        <div className="rounded-soft border border-line bg-white/90 px-5 py-6 shadow-sm sm:px-8 sm:py-8">
          <dl className="grid gap-x-6 gap-y-3 border-b border-line pb-5 text-sm sm:grid-cols-2">
            <div>
              <dt className="text-xs font-medium tracking-[0.12em] text-ink-subtle uppercase">
                Email
              </dt>
              <dd className="mt-1 break-all text-ink">{profileData.email}</dd>
            </div>
            <div>
              <dt className="text-xs font-medium tracking-[0.12em] text-ink-subtle uppercase">
                Member since
              </dt>
              <dd className="mt-1 text-ink">
                {formatDateTime(profileData.createdAt)}
              </dd>
            </div>
          </dl>

          <form
            noValidate
            onSubmit={onSubmit}
            className="mt-5 flex flex-col gap-4"
            aria-describedby={formError ? 'profile-form-error' : undefined}
          >
            {formError ? (
              <div id="profile-form-error">
                <Alert tone="error">{formError}</Alert>
              </div>
            ) : null}
            {saved ? (
              <Alert tone="success">Your profile has been updated.</Alert>
            ) : null}

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                id="profile-first-name"
                label="First name"
                autoComplete="given-name"
                registration={register('firstName')}
                error={errors.firstName?.message}
              />
              <TextField
                id="profile-last-name"
                label="Last name"
                autoComplete="family-name"
                registration={register('lastName')}
                error={errors.lastName?.message}
              />
            </div>
            <TextField
              id="profile-phone"
              label="Phone (optional)"
              type="tel"
              autoComplete="tel"
              inputMode="tel"
              hint="Sri Lankan mobile, for example 0712345678 or +94712345678. Leave empty to clear."
              registration={register('phone')}
              error={errors.phone?.message}
            />

            <div className="mt-1 flex flex-wrap items-center gap-3">
              <button
                type="submit"
                disabled={pending || !isDirty}
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-base font-medium text-white transition-colors hover:bg-ink/90 disabled:opacity-60"
              >
                {pending ? 'Saving…' : 'Save changes'}
              </button>
              <button
                type="button"
                disabled={pending || !isDirty}
                onClick={() => {
                  setFormError(null);
                  setSaved(false);
                  reset(profileValues(profileData));
                }}
                className="inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-5 text-sm font-medium text-ink transition-colors hover:bg-offwhite disabled:opacity-60"
              >
                Discard changes
              </button>
            </div>
          </form>
        </div>
      ) : null}
    </section>
  );
}

export default ProfilePage;
