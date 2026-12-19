import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { renderWithProviders } from '@/test/render';
import { ServerFacts } from './ServerFacts';

const info: Schemas['ServerInfo'] = { apiVersion: '1.0.0', serverVersion: '0.1.0', installationType: 'home' };

describe('ServerFacts', () => {
  it('shows the server version and installation type', () => {
    renderWithProviders(<ServerFacts info={info} />);

    expect(screen.getByText('0.1.0')).toBeInTheDocument();
    expect(screen.getByText('1.0.0')).toBeInTheDocument();
    expect(screen.getByText('Home')).toBeInTheDocument();
  });
});
