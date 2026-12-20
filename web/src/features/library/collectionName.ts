import type { TFunction } from 'i18next';
import { ApiError } from '@/shared/api';

const NAME_CODES = {
  'content.collection-name-taken': 'collectionName.taken',
  'content.collection-name-reserved': 'collectionName.reserved',
  'content.collection-name-invalid': 'collectionName.invalid',
} as const;

/** The name field's message for a refused collection name (CORE-COL-3), or `undefined` for other errors. */
export function collectionNameError(t: TFunction, error: unknown, name: string): string | undefined {
  if (!(error instanceof ApiError) || !error.code || !(error.code in NAME_CODES)) return undefined;
  return t(NAME_CODES[error.code as keyof typeof NAME_CODES], { name: name.trim() });
}

export const NAME_MAX = 100;
