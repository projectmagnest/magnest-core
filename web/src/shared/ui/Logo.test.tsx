import { render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import '@/i18n';
// The tab icon is served as a file (public/); ?raw reads its text without bundling it.
import favicon from '../../../public/favicon.svg?raw';
import { Logo } from './Logo';
import { LOGO_PATH, LOGO_VIEW_BOX } from './logoMark';

describe('Logo', () => {
  it('draws the white mark alone at 28px, with the PRD viewBox and no frame', () => {
    const { container } = render(<Logo />);

    const svg = container.querySelector('svg');
    expect(svg).toHaveAttribute('width', '28');
    expect(svg).toHaveAttribute('height', '28');
    expect(svg).toHaveAttribute('viewBox', '71.5 64.5 290 290');
    expect(svg?.querySelectorAll('rect')).toHaveLength(0);
    const paths = svg?.querySelectorAll('path');
    expect(paths).toHaveLength(1);
    expect(paths?.[0]).toHaveAttribute('fill', '#FFFFFF');
    expect(paths?.[0]).toHaveAttribute('d', LOGO_PATH);
  });

  it('lets screen readers read the name once: the mark is decorative', () => {
    const { container } = render(<Logo />);

    expect(container.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
    expect(screen.getAllByText('Magnest')).toHaveLength(1);
    expect(container).toHaveTextContent(/^Magnest$/);
  });

  it('uses the same mark as the browser tab icon', () => {
    expect(favicon).toContain(`viewBox="${LOGO_VIEW_BOX}"`);
    expect(favicon).toContain(`d="${LOGO_PATH}"`);
  });
});
