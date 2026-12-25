import type { FieldValues, Path, UseFormSetError } from 'react-hook-form';
import type { ApiProblem } from '../../lib/errors';

/**
 * Copies server fieldErrors onto matching React Hook Form fields. Returns true
 * when at least one field error was applied so pages can avoid a duplicate
 * form-level alert.
 */
export function applyServerFieldErrors<T extends FieldValues>(
  problem: ApiProblem | null,
  fields: readonly Path<T>[],
  setError: UseFormSetError<T>,
): boolean {
  if (!problem?.fieldErrors?.length) {
    return false;
  }
  let applied = false;
  for (const violation of problem.fieldErrors) {
    if ((fields as readonly string[]).includes(violation.field)) {
      setError(violation.field as Path<T>, {
        type: 'server',
        message: violation.message,
      });
      applied = true;
    }
  }
  return applied;
}
