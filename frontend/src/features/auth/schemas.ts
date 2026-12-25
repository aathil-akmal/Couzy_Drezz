import { z } from 'zod';

export const PHONE_PATTERN = /^(?:$|07\d{8}|\+947\d{8})$/;
export const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

function byteLength(value: string): number {
  return new TextEncoder().encode(value).length;
}

/** Mirrors the backend PasswordPolicy messages for inline form feedback. */
export function passwordViolation(password: string): string | null {
  if (byteLength(password) > 72) {
    return 'Password must be at most 72 bytes.';
  }
  if (password.length < 8) {
    return 'Password must be at least 8 characters.';
  }
  if (!/[A-Za-z]/.test(password) || !/\d/.test(password)) {
    return 'Password must contain at least one letter and one digit.';
  }
  return null;
}

const emailField = z
  .string()
  .trim()
  .min(1, 'Email is required.')
  .max(254, 'Email must be at most 254 characters.')
  .regex(EMAIL_PATTERN, 'Enter a valid email address.');

const newPasswordField = z
  .string()
  .min(1, 'Password is required.')
  .superRefine((value, context) => {
    const violation = passwordViolation(value);
    if (violation !== null) {
      context.addIssue({ code: 'custom', message: violation });
    }
  });

const phoneField = z
  .string()
  .trim()
  .max(30, 'Phone must be at most 30 characters.')
  .regex(PHONE_PATTERN, 'Phone must be in 07XXXXXXXX or +947XXXXXXXX form.');

export const loginSchema = z.object({
  email: emailField,
  password: z.string().min(1, 'Password is required.'),
});
export type LoginFormValues = z.infer<typeof loginSchema>;

export const registerSchema = z.object({
  firstName: z
    .string()
    .trim()
    .min(1, 'First name is required.')
    .max(80, 'First name must be at most 80 characters.'),
  lastName: z
    .string()
    .trim()
    .min(1, 'Last name is required.')
    .max(80, 'Last name must be at most 80 characters.'),
  email: emailField,
  phone: phoneField.optional().or(z.literal('')),
  password: newPasswordField,
});
export type RegisterFormValues = z.infer<typeof registerSchema>;

export const forgotPasswordSchema = z.object({
  email: emailField,
});
export type ForgotPasswordFormValues = z.infer<typeof forgotPasswordSchema>;

export const resetPasswordSchema = z
  .object({
    newPassword: newPasswordField,
    confirmNewPassword: z.string().min(1, 'Confirm your new password.'),
  })
  .refine((values) => values.newPassword === values.confirmNewPassword, {
    path: ['confirmNewPassword'],
    message: 'Passwords do not match.',
  });
export type ResetPasswordFormValues = z.infer<typeof resetPasswordSchema>;

export const profileSchema = z.object({
  firstName: z
    .string()
    .trim()
    .min(1, 'First name is required.')
    .max(80, 'First name must be at most 80 characters.'),
  lastName: z
    .string()
    .trim()
    .min(1, 'Last name is required.')
    .max(80, 'Last name must be at most 80 characters.'),
  phone: phoneField.optional().or(z.literal('')),
});
export type ProfileFormValues = z.infer<typeof profileSchema>;

export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Current password is required.'),
    newPassword: newPasswordField,
    confirmNewPassword: z.string().min(1, 'Confirm your new password.'),
  })
  .refine((values) => values.newPassword === values.confirmNewPassword, {
    path: ['confirmNewPassword'],
    message: 'Passwords do not match.',
  });
export type ChangePasswordFormValues = z.infer<typeof changePasswordSchema>;
