import createClient from 'openapi-fetch';
import type { components, paths } from './generated/schema';

/** Cookie and header of Spring Security's CSRF protection (single-page-app mode). */
const CSRF_COOKIE = 'XSRF-TOKEN';
const CSRF_HEADER = 'X-XSRF-TOKEN';
const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

/** Reads a cookie that scripts may read (the session cookie itself is HttpOnly and never visible here). */
export function readCookie(name: string): string | undefined {
  const prefix = `${name}=`;
  const entry = document.cookie.split('; ').find((part) => part.startsWith(prefix));
  return entry ? decodeURIComponent(entry.slice(prefix.length)) : undefined;
}

/**
 * Typed HTTP client for the Magnest API. Types are generated from api-spec (pnpm generate),
 * so a changed contract shows up as a TypeScript error.
 */
export const api = createClient<paths>({
  baseUrl: globalThis.location.origin,
  credentials: 'same-origin',
  // Look fetch up on every call, so test interceptors (MSW) installed later are used.
  fetch: (request) => globalThis.fetch(request),
});

// Every state-changing request carries the CSRF token from the cookie the server sets on any response.
api.use({
  onRequest({ request }) {
    if (SAFE_METHODS.has(request.method)) return request;
    const token = readCookie(CSRF_COOKIE);
    if (token) request.headers.set(CSRF_HEADER, token);
    return request;
  },
});

export type Schemas = components['schemas'];

/** Thrown for every non-2xx answer. `code` is the stable problem code, e.g. `users.username-taken`. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string | undefined,
    message: string,
    /** For 429: seconds until the next attempt may be made. */
    readonly retryAfterSeconds?: number,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

/** Unwraps an openapi-fetch result: returns data or throws [ApiError]. */
export function unwrap<T>(result: { data?: T; error?: unknown; response: Response }): T {
  if (result.data !== undefined) return result.data;
  if (result.response.ok) return undefined as T;
  const problem = result.error as Partial<Schemas['Problem']> | undefined;
  throw new ApiError(
    result.response.status,
    problem?.code,
    problem?.detail ?? result.response.statusText,
    problem?.retryAfterSeconds,
  );
}
