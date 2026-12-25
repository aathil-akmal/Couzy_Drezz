import type { FieldErrors, FieldValues, Resolver } from 'react-hook-form';
import type { ZodType } from 'zod';

/**
 * Small React Hook Form resolver for Zod. Keeps validation schemas as the
 * single source of truth without adding a dependency for a five-line adapter.
 */
export function zodResolver<TFieldValues extends FieldValues>(
  schema: ZodType<TFieldValues>,
): Resolver<TFieldValues> {
  return async (values) => {
    const result = schema.safeParse(values);
    if (result.success) {
      return { values: result.data, errors: {} };
    }
    const errors: Record<string, { type: string; message: string }> = {};
    for (const issue of result.error.issues) {
      const name = issue.path.join('.');
      if (name && !errors[name]) {
        errors[name] = { type: issue.code, message: issue.message };
      }
    }
    return {
      values: {},
      errors: errors as unknown as FieldErrors<TFieldValues>,
    };
  };
}
