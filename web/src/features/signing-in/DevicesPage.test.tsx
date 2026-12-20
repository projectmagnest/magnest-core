import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const weeksAgo = (weeks: number) => new Date(Date.now() - weeks * 7 * 24 * 3600 * 1000).toISOString();

const devices: Schemas['Device'][] = [
  {
    id: 'a',
    kind: 'browser',
    browserName: 'Safari',
    osName: 'macOS',
    lastUsedAt: new Date().toISOString(),
    current: true,
  },
  { id: 'b', kind: 'browser', browserName: 'Firefox', osName: 'Windows', lastUsedAt: weeksAgo(3), current: false },
  { id: 'c', kind: 'browser', lastUsedAt: weeksAgo(1), current: false },
];

function deviceServer() {
  let list = devices;
  const calls: string[] = [];
  server.use(
    http.get('*/api/v1/auth/devices', () => HttpResponse.json(list)),
    http.delete('*/api/v1/auth/devices/:id', ({ params }) => {
      calls.push(`delete ${String(params['id'])}`);
      list = list.filter((device) => device.id !== params['id']);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/auth/devices/sign-out-others', () => {
      calls.push('others');
      list = list.filter((device) => device.current);
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return calls;
}

describe('DevicesPage', () => {
  it('CORE-AUTH-8: lists the browsers with their last use, this one marked', async () => {
    fakeServer({ setup: completed, user: admin });
    deviceServer();
    renderApp('/settings/devices');

    const items = within(await screen.findByRole('list')).getAllByRole('listitem');
    expect(items).toHaveLength(3);
    expect(items[0]).toHaveTextContent('Safari on macOS');
    expect(items[0]).toHaveTextContent('Active now');
    expect(items[0]).toHaveTextContent('This browser');
    expect(items[1]).toHaveTextContent('Firefox on Windows');
    expect(items[1]).toHaveTextContent('3 weeks ago');
    expect(items[2]).toHaveTextContent('Unknown browser');
    expect(screen.getAllByRole('button', { name: /^Sign out: / })).toHaveLength(2);
  });

  it('CORE-AUTH-8: signs out one device', async () => {
    fakeServer({ setup: completed, user: admin });
    const calls = deviceServer();
    renderApp('/settings/devices');

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out: Firefox on Windows' }));

    await waitFor(() => {
      expect(screen.queryByText('Firefox on Windows')).not.toBeInTheDocument();
    });
    expect(screen.getAllByRole('listitem')).toHaveLength(2);
    expect(calls).toEqual(['delete b']);
  });

  it('CORE-AUTH-8: signs out all others', async () => {
    fakeServer({ setup: completed, user: admin });
    const calls = deviceServer();
    renderApp('/settings/devices');

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out all others' }));

    expect(await screen.findByText('You are signed in only here.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Sign out all others' })).not.toBeInTheDocument();
    expect(calls).toEqual(['others']);
  });
});
