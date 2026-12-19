import createClient from 'openapi-fetch';
import type { components, paths } from './generated/schema';

/**
 * Typed HTTP client for the Magnest API. Types are generated from api-spec (pnpm generate),
 * so a changed contract shows up as a TypeScript error.
 */
export const api = createClient<paths>({
  baseUrl: globalThis.location.origin,
  // Look fetch up on every call, so test interceptors (MSW) installed later are used.
  fetch: (request) => globalThis.fetch(request),
});

export type Schemas = components['schemas'];

/** Thrown for every non-2xx answer. `code` is the stable problem code, e.g. `users.username-taken`. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | undefined,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

/** Unwraps an openapi-fetch result: returns data or throws [ApiError]. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.data !== undefined) return result.data;
  const problem = result.error as Partial<Schemas['Problem']> | undefined;
  throw new ApiError(result.response.status, problem?.code, problem?.detail ?? result.response.statusText);
}
