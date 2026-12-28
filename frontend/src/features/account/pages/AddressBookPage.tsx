import { useEffect, useState } from 'react';
import { useForm, useWatch } from 'react-hook-form';
import { Alert } from '../../../components/ui/Alert';
import { TextField } from '../../../components/ui/TextField';
import { EmptyState, ErrorState } from '../../../components/common/States';
import { messageForProblem, problemFromError } from '../../../lib/errors';
import { zodResolver } from '../../../lib/zodResolver';
import { applyServerFieldErrors } from '../../auth/formErrors';
import {
  useAddresses,
  useCreateAddress,
  useDeleteAddress,
  useSetDefaultAddress,
  useUpdateAddress,
} from '../hooks/useAddresses';
import {
  districtsForProvince,
  SRI_LANKA_PROVINCES,
  type Address,
} from '../model/types';
import {
  addressSchema,
  EMPTY_ADDRESS_FORM,
  type AddressFormValues,
} from '../schemas';

const FIELD_NAMES = [
  'label',
  'recipientName',
  'phone',
  'line1',
  'line2',
  'province',
  'district',
  'city',
  'postalCode',
] as const;

const secondaryButton =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-line bg-white px-4 text-sm font-medium text-ink hover:bg-offwhite disabled:opacity-60';

const primaryButton =
  'inline-flex min-h-touch items-center justify-center rounded-pill border border-ink bg-ink px-5 text-sm font-medium text-white hover:bg-ink/90 disabled:opacity-60';

function toFormValues(address: Address): AddressFormValues {
  return {
    label: address.label ?? '',
    recipientName: address.recipientName,
    phone: address.phone,
    line1: address.line1,
    line2: address.line2 ?? '',
    province: address.province,
    district: address.district,
    city: address.city,
    postalCode: address.postalCode,
    isDefaultShipping: address.isDefaultShipping,
    isDefaultBilling: address.isDefaultBilling,
  };
}

export function AddressBookPage() {
  const addresses = useAddresses();
  const create = useCreateAddress();
  const update = useUpdateAddress();
  const remove = useDeleteAddress();
  const setDefault = useSetDefaultAddress();

  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<number | null>(null);
  const [confirmDeleteId, setConfirmDeleteId] = useState<number | null>(null);
  const [formError, setFormError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    reset,
    setValue,
    setError,
    control,
    getValues,
    formState: { errors },
  } = useForm<AddressFormValues>({
    resolver: zodResolver(addressSchema),
    defaultValues: EMPTY_ADDRESS_FORM,
    mode: 'onSubmit',
  });

  const province = useWatch({ control, name: 'province' }) ?? '';
  const districtOptions = districtsForProvince(province);

  useEffect(() => {
    const current = getValues('district');
    if (current && !districtOptions.includes(current)) {
      setValue('district', '');
    }
  }, [districtOptions, getValues, setValue]);

  const openCreate = () => {
    setEditingId(null);
    setFormError(null);
    reset({ ...EMPTY_ADDRESS_FORM, province: 'Western' });
    setFormOpen(true);
  };

  const openEdit = (address: Address) => {
    setEditingId(address.id);
    setFormError(null);
    setConfirmDeleteId(null);
    reset(toFormValues(address));
    setFormOpen(true);
  };

  const closeForm = () => {
    setFormOpen(false);
    setEditingId(null);
    setFormError(null);
  };

  const mutationPending = create.isPending || update.isPending;

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    setNotice(null);
    const input = {
      label: values.label.trim() === '' ? null : values.label.trim(),
      recipientName: values.recipientName.trim(),
      phone: values.phone.trim(),
      line1: values.line1.trim(),
      line2: values.line2.trim() === '' ? null : values.line2.trim(),
      province: values.province,
      district: values.district,
      city: values.city.trim(),
      postalCode: values.postalCode.trim(),
      countryCode: 'LK' as const,
      isDefaultShipping: values.isDefaultShipping,
      isDefaultBilling: values.isDefaultBilling,
    };
    const onError = (error: unknown) => {
      const problem = problemFromError(error);
      const applied = applyServerFieldErrors(problem, FIELD_NAMES, setError);
      if (!applied) {
        setFormError(messageForProblem(problem));
      }
    };
    if (editingId === null) {
      create.mutate(input, {
        onSuccess: () => {
          setNotice('Address added to your address book.');
          closeForm();
        },
        onError,
      });
    } else {
      update.mutate(
        { id: editingId, input },
        {
          onSuccess: () => {
            setNotice('Address updated.');
            closeForm();
          },
          onError,
        },
      );
    }
  });

  const makeDefault = (id: number, type: 'SHIPPING' | 'BILLING') => {
    setActionError(null);
    setNotice(null);
    setDefault.mutate(
      { id, type },
      {
        onSuccess: () =>
          setNotice(
            type === 'SHIPPING'
              ? 'Default shipping address updated.'
              : 'Default billing address updated.',
          ),
        onError: (error) =>
          setActionError(messageForProblem(problemFromError(error))),
      },
    );
  };

  const confirmDelete = (id: number) => {
    setActionError(null);
    setNotice(null);
    remove.mutate(id, {
      onSuccess: () => {
        setConfirmDeleteId(null);
        setNotice('Address removed. Past orders keep their saved address.');
      },
      onError: (error) =>
        setActionError(messageForProblem(problemFromError(error))),
    });
  };

  return (
    <section
      aria-labelledby="addresses-heading"
      className="flex flex-col gap-5"
    >
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="text-xs font-medium tracking-[0.16em] text-ink-muted uppercase">
            Account
          </p>
          <h1
            id="addresses-heading"
            className="mt-2 font-display text-3xl font-medium tracking-tight sm:text-4xl"
          >
            Address book
          </h1>
          <p className="mt-2 text-sm text-ink-muted">
            Shipping and billing addresses for Sri Lanka. Order addresses are
            saved as snapshots at checkout.
          </p>
        </div>
        {!formOpen ? (
          <button type="button" onClick={openCreate} className={primaryButton}>
            Add address
          </button>
        ) : null}
      </div>

      {notice ? <Alert tone="success">{notice}</Alert> : null}
      {actionError ? <Alert tone="error">{actionError}</Alert> : null}

      {formOpen ? (
        <form
          noValidate
          onSubmit={onSubmit}
          aria-label={editingId === null ? 'Add address' : 'Edit address'}
          className="flex flex-col gap-4 rounded-soft border border-line bg-white/90 p-5 shadow-sm"
        >
          <h2 className="font-display text-xl font-medium">
            {editingId === null ? 'Add a new address' : 'Edit address'}
          </h2>

          {formError ? <Alert tone="error">{formError}</Alert> : null}

          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              id="address-label"
              label="Label (optional)"
              placeholder="Home, Work"
              registration={register('label')}
              error={errors.label?.message}
            />
            <TextField
              id="address-recipient"
              label="Recipient name"
              autoComplete="name"
              registration={register('recipientName')}
              error={errors.recipientName?.message}
            />
            <TextField
              id="address-phone"
              label="Phone"
              inputMode="tel"
              placeholder="07XXXXXXXX or +947XXXXXXXX"
              hint="Sri Lankan mobile number."
              registration={register('phone')}
              error={errors.phone?.message}
            />
            <TextField
              id="address-line1"
              label="Address line 1"
              autoComplete="address-line1"
              registration={register('line1')}
              error={errors.line1?.message}
            />
            <TextField
              id="address-line2"
              label="Address line 2 (optional)"
              autoComplete="address-line2"
              registration={register('line2')}
              error={errors.line2?.message}
            />
            <div className="flex flex-col gap-1.5">
              <label
                htmlFor="address-province"
                className="text-sm font-medium text-ink"
              >
                Province
              </label>
              <select
                id="address-province"
                {...register('province')}
                aria-invalid={errors.province ? true : undefined}
                className="min-h-touch w-full rounded-soft border border-line bg-white px-3.5 py-2 text-base text-ink focus-visible:border-ink"
              >
                <option value="">Select province</option>
                {SRI_LANKA_PROVINCES.map((name) => (
                  <option key={name} value={name}>
                    {name}
                  </option>
                ))}
              </select>
              {errors.province ? (
                <p role="alert" className="text-sm font-medium text-ink">
                  {errors.province.message}
                </p>
              ) : null}
            </div>
            <div className="flex flex-col gap-1.5">
              <label
                htmlFor="address-district"
                className="text-sm font-medium text-ink"
              >
                District
              </label>
              <select
                id="address-district"
                {...register('district')}
                disabled={districtOptions.length === 0}
                aria-invalid={errors.district ? true : undefined}
                className="min-h-touch w-full rounded-soft border border-line bg-white px-3.5 py-2 text-base text-ink focus-visible:border-ink disabled:bg-offwhite"
              >
                <option value="">Select district</option>
                {districtOptions.map((name) => (
                  <option key={name} value={name}>
                    {name}
                  </option>
                ))}
              </select>
              {errors.district ? (
                <p role="alert" className="text-sm font-medium text-ink">
                  {errors.district.message}
                </p>
              ) : null}
            </div>
            <TextField
              id="address-city"
              label="City"
              autoComplete="address-level2"
              registration={register('city')}
              error={errors.city?.message}
            />
            <TextField
              id="address-postal"
              label="Postal code"
              inputMode="numeric"
              maxLength={5}
              placeholder="00100"
              registration={register('postalCode')}
              error={errors.postalCode?.message}
            />
            <div className="flex flex-col gap-2 sm:col-span-2">
              <label className="inline-flex min-h-touch items-center gap-2 text-sm text-ink">
                <input
                  type="checkbox"
                  {...register('isDefaultShipping')}
                  className="size-5 accent-ink"
                />
                Use as default shipping address
              </label>
              <label className="inline-flex min-h-touch items-center gap-2 text-sm text-ink">
                <input
                  type="checkbox"
                  {...register('isDefaultBilling')}
                  className="size-5 accent-ink"
                />
                Use as default billing address
              </label>
              <p className="text-xs text-ink-muted">
                Country: Sri Lanka (LK). We currently deliver within Sri Lanka
                only.
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-2">
            <button
              type="submit"
              disabled={mutationPending}
              className={primaryButton}
            >
              {mutationPending
                ? 'Saving...'
                : editingId === null
                  ? 'Save address'
                  : 'Update address'}
            </button>
            <button
              type="button"
              onClick={closeForm}
              disabled={mutationPending}
              className={secondaryButton}
            >
              Cancel
            </button>
          </div>
        </form>
      ) : null}

      {addresses.isPending ? (
        <div role="status" aria-live="polite" className="flex flex-col gap-3">
          <span className="sr-only">Loading your addresses...</span>
          {Array.from({ length: 2 }, (_, index) => (
            <div
              key={index}
              aria-hidden="true"
              className="h-32 animate-pulse rounded-soft border border-line bg-white/70"
            />
          ))}
        </div>
      ) : addresses.isError ? (
        <ErrorState
          title="We couldn't load your addresses."
          message="Please check your connection and try again."
          onRetry={() => void addresses.refetch()}
          retrying={addresses.isFetching}
        />
      ) : addresses.data.length === 0 ? (
        <EmptyState title="No addresses saved yet">
          Add a shipping address to speed up checkout.
        </EmptyState>
      ) : (
        <ul className="flex flex-col gap-3">
          {addresses.data.map((address) => {
            const isConfirming = confirmDeleteId === address.id;
            return (
              <li
                key={address.id}
                className="flex flex-col gap-3 rounded-soft border border-line bg-white/90 p-4 shadow-sm"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-medium text-ink">
                      {address.label ?? 'Address'}
                    </p>
                    <p className="text-sm text-ink-muted">
                      {address.recipientName} - {address.phone}
                    </p>
                  </div>
                  <div className="flex flex-wrap gap-1.5">
                    {address.isDefaultShipping ? (
                      <span className="rounded-pill bg-lilac/60 px-3 py-1 text-xs font-medium text-ink">
                        Default shipping
                      </span>
                    ) : null}
                    {address.isDefaultBilling ? (
                      <span className="rounded-pill bg-sage/50 px-3 py-1 text-xs font-medium text-ink">
                        Default billing
                      </span>
                    ) : null}
                  </div>
                </div>
                <address className="text-sm leading-relaxed text-ink not-italic">
                  {address.line1}
                  {address.line2 ? (
                    <>
                      <br />
                      {address.line2}
                    </>
                  ) : null}
                  <br />
                  {address.city}, {address.district}, {address.province}{' '}
                  {address.postalCode}
                  <br />
                  Sri Lanka ({address.countryCode})
                </address>
                <div className="flex flex-wrap gap-2">
                  <button
                    type="button"
                    onClick={() => openEdit(address)}
                    className={secondaryButton}
                  >
                    Edit
                  </button>
                  {!address.isDefaultShipping ? (
                    <button
                      type="button"
                      onClick={() => makeDefault(address.id, 'SHIPPING')}
                      disabled={setDefault.isPending}
                      className={secondaryButton}
                    >
                      Make default shipping
                    </button>
                  ) : null}
                  {!address.isDefaultBilling ? (
                    <button
                      type="button"
                      onClick={() => makeDefault(address.id, 'BILLING')}
                      disabled={setDefault.isPending}
                      className={secondaryButton}
                    >
                      Make default billing
                    </button>
                  ) : null}
                  {isConfirming ? (
                    <>
                      <button
                        type="button"
                        onClick={() => confirmDelete(address.id)}
                        disabled={remove.isPending}
                        className="inline-flex min-h-touch items-center rounded-pill border border-ink bg-ink px-4 text-sm font-medium text-white disabled:opacity-60"
                      >
                        {remove.isPending ? 'Removing...' : 'Confirm delete'}
                      </button>
                      <button
                        type="button"
                        onClick={() => setConfirmDeleteId(null)}
                        className={secondaryButton}
                      >
                        Keep address
                      </button>
                    </>
                  ) : (
                    <button
                      type="button"
                      onClick={() => setConfirmDeleteId(address.id)}
                      className={secondaryButton}
                    >
                      Delete
                    </button>
                  )}
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

export default AddressBookPage;
