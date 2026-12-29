import { z } from 'zod';
import { districtsForProvince, SRI_LANKA_PROVINCES } from './model/types';

export const ADDRESS_PHONE_PATTERN = /^(?:07\d{8}|\+947\d{8})$/;
export const ADDRESS_POSTAL_PATTERN = /^\d{5}$/;

export const addressSchema = z
  .object({
    label: z.string().trim().max(30, 'Label must be at most 30 characters.'),
    recipientName: z
      .string()
      .trim()
      .min(1, 'Recipient name is required.')
      .max(160, 'Recipient name must be at most 160 characters.'),
    phone: z
      .string()
      .trim()
      .min(1, 'Phone is required.')
      .regex(
        ADDRESS_PHONE_PATTERN,
        'Phone must be in 07XXXXXXXX or +947XXXXXXXX form.',
      ),
    line1: z
      .string()
      .trim()
      .min(1, 'Address line 1 is required.')
      .max(200, 'Address line 1 must be at most 200 characters.'),
    line2: z
      .string()
      .trim()
      .max(200, 'Address line 2 must be at most 200 characters.'),
    province: z
      .string()
      .refine(
        (value) => SRI_LANKA_PROVINCES.includes(value),
        'Select one of the nine Sri Lankan provinces.',
      ),
    district: z.string().min(1, 'District is required.'),
    city: z
      .string()
      .trim()
      .min(1, 'City is required.')
      .max(100, 'City must be at most 100 characters.'),
    postalCode: z
      .string()
      .trim()
      .min(1, 'Postal code is required.')
      .regex(
        ADDRESS_POSTAL_PATTERN,
        'Postal code must be exactly five digits.',
      ),
    isDefaultShipping: z.boolean(),
    isDefaultBilling: z.boolean(),
  })
  .superRefine((values, context) => {
    const districts = districtsForProvince(values.province);
    if (values.district && !districts.includes(values.district)) {
      context.addIssue({
        code: 'custom',
        path: ['district'],
        message: 'District must be in the selected province.',
      });
    }
  });

export type AddressFormValues = z.infer<typeof addressSchema>;

export const EMPTY_ADDRESS_FORM: AddressFormValues = {
  label: '',
  recipientName: '',
  phone: '',
  line1: '',
  line2: '',
  province: '',
  district: '',
  city: '',
  postalCode: '',
  isDefaultShipping: false,
  isDefaultBilling: false,
};
