import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it } from 'vitest';
import { server } from '@/test/server';
import { api, ApiError, unwrap } from './client';

describe('api client', () => {
  afterEach(() => {
    document.cookie = 'XSRF-TOKEN=; max-age=0';
  });

  it('sends the CSRF token from the cookie with state-changing requests', async () => {
    document.cookie = 'XSRF-TOKEN=token-123';
    let header: string | null = 'not called';
    server.use(
      http.delete('*/api/v1/auth/session', ({ request }) => {
        header = request.headers.get('X-XSRF-TOKEN');
        return new HttpResponse(null, { status: 204 });
      }),
    );

    unwrap(await api.DELETE('/api/v1/auth/session'));

    expect(header).toBe('token-123');
  });

  it('does not send it with reads', async () => {
    document.cookie = 'XSRF-TOKEN=token-123';
    let header: string | null = 'not called';
    server.use(
      http.get('*/api/v1/setup', ({ request }) => {
        header = request.headers.get('X-XSRF-TOKEN');
        return HttpResponse.json({
          open: true,
          setupCodeRequired: false,
          httpsRequired: false,
          secureConnection: false,
        });
      }),
    );

    await api.GET('/api/v1/setup');

    expect(header).toBeNull();
  });

  it('turns a problem into an ApiError with code and wait time', async () => {
    server.use(
      http.post('*/api/v1/setup', () =>
        HttpResponse.json(
          {
            type: 'about:blank',
            title: 'Too Many Requests',
            status: 429,
            code: 'setup.too-many-attempts',
            retryAfterSeconds: 60,
          },
          { status: 429 },
        ),
      ),
    );

    const result = await api.POST('/api/v1/setup', { body: { username: 'a', displayName: 'A', password: 'p' } });

    expect(() => unwrap(result)).toThrow(ApiError);
    try {
      unwrap(result);
    } catch (error) {
      expect(error).toMatchObject({ status: 429, code: 'setup.too-many-attempts', retryAfterSeconds: 60 });
    }
  });
});
