import { screen } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { renderWithProviders } from '@/test/render';
import { server } from '@/test/server';
import { ServerInfoPage } from './ServerInfoPage';

const info: Schemas['ServerInfo'] = { apiVersion: '1.0.0', serverVersion: '0.1.0', installationType: 'home' };

describe('ServerInfoPage', () => {
  it('shows the server version and installation type', async () => {
    server.use(http.get('*/api/v1/server/info', () => HttpResponse.json(info)));

    renderWithProviders(<ServerInfoPage />);

    expect(await screen.findByText('0.1.0')).toBeInTheDocument();
    expect(screen.getByText('Home')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Your nest is ready' })).toBeInTheDocument();
  });

  it('explains when the server cannot be reached', async () => {
    server.use(http.get('*/api/v1/server/info', () => HttpResponse.error()));

    renderWithProviders(<ServerInfoPage />);

    expect(await screen.findByRole('alert')).toHaveTextContent("The server can't be reached");
  });
});
