export interface Address {
  id: number;
  label: string | null;
  recipientName: string;
  phone: string;
  line1: string;
  line2: string | null;
  province: string;
  district: string;
  city: string;
  postalCode: string;
  countryCode: string;
  isDefaultShipping: boolean;
  isDefaultBilling: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AddressInput {
  label?: string | null;
  recipientName: string;
  phone: string;
  line1: string;
  line2?: string | null;
  province: string;
  district: string;
  city: string;
  postalCode: string;
  countryCode: 'LK';
  isDefaultShipping?: boolean;
  isDefaultBilling?: boolean;
}

export type DefaultAddressType = 'SHIPPING' | 'BILLING';

/** The nine Sri Lankan provinces and their twenty-five districts. */
export const SRI_LANKA_DISTRICTS: Record<string, readonly string[]> = {
  Western: ['Colombo', 'Gampaha', 'Kalutara'],
  Central: ['Kandy', 'Matale', 'Nuwara Eliya'],
  Southern: ['Galle', 'Matara', 'Hambantota'],
  Uva: ['Badulla', 'Monaragala'],
  Sabaragamuwa: ['Ratnapura', 'Kegalle'],
  'North Western': ['Kurunegala', 'Puttalam'],
  'North Central': ['Anuradhapura', 'Polonnaruwa'],
  Northern: ['Jaffna', 'Kilinochchi', 'Mannar', 'Vavuniya', 'Mullaitivu'],
  Eastern: ['Trincomalee', 'Batticaloa', 'Ampara'],
};

export const SRI_LANKA_PROVINCES = Object.keys(SRI_LANKA_DISTRICTS);

export function districtsForProvince(province: string): readonly string[] {
  return SRI_LANKA_DISTRICTS[province] ?? [];
}
