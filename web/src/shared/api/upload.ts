import { ApiError, readCookie, type Schemas } from './client';

export interface UploadRequest {
  /** Path and query, e.g. `/api/v1/images?mode=original`. */
  path: string;
  body: Blob;
  /** Bytes sent so far; called while the body goes out. */
  onProgress?: ((sent: number) => void) | undefined;
  signal?: AbortSignal | undefined;
}

/** Status 0 of [ApiError]: the connection broke, nothing was answered. */
export const CONNECTION_LOST = 0;

/**
 * Sends a file as the request body with progress (`fetch` reports none for uploads), with the CSRF header like the
 * API client. Answers the parsed JSON and the status; throws [ApiError] for non-2xx answers (status 0 when the
 * connection broke) and an `AbortError` when [UploadRequest.signal] aborts.
 */
export function upload({ path, body, onProgress, signal }: UploadRequest): Promise<{ status: number; data: unknown }> {
  return new Promise((resolve, reject) => {
    const request = new XMLHttpRequest();
    const abort = () => {
      request.abort();
    };
    request.open('POST', new URL(path, globalThis.location.origin).toString());
    request.withCredentials = true;
    request.setRequestHeader('Content-Type', 'application/octet-stream');
    const token = readCookie('XSRF-TOKEN');
    if (token) request.setRequestHeader('X-XSRF-TOKEN', token);
    request.upload.addEventListener('progress', (event) => {
      onProgress?.(event.loaded);
    });
    request.addEventListener('load', () => {
      signal?.removeEventListener('abort', abort);
      const text = request.responseText;
      let json: unknown;
      try {
        json = text ? JSON.parse(text) : undefined;
      } catch {
        json = undefined;
      }
      if (request.status >= 200 && request.status < 300) {
        resolve({ status: request.status, data: json });
        return;
      }
      const problem = json as Partial<Schemas['Problem']> | undefined;
      reject(
        new ApiError(request.status, problem?.code, problem?.detail ?? request.statusText, problem?.retryAfterSeconds),
      );
    });
    request.addEventListener('error', () => {
      signal?.removeEventListener('abort', abort);
      reject(new ApiError(CONNECTION_LOST, undefined, 'Connection lost'));
    });
    request.addEventListener('abort', () => {
      reject(new DOMException('The upload was cancelled', 'AbortError'));
    });
    if (signal?.aborted) {
      reject(new DOMException('The upload was cancelled', 'AbortError'));
      return;
    }
    signal?.addEventListener('abort', abort);
    request.send(body);
  });
}
