import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

describe('UnsortedPage', () => {
  it('CORE-COL-8: shows the images in no collection, newest saved first, and cannot be edited', async () => {
    signedIn();
    const images = [image(3), image(2), image(1)];
    fakeContent({ images, collections: [collection(1, 'Skies', [image(2).id])] });
    renderApp('/collections/unsorted');

    expect(await screen.findByRole('heading', { name: 'Unsorted' })).toBeInTheDocument();
    expect(await screen.findByText('2 images · not in any collection yet')).toBeInTheDocument();
    const grid = await screen.findByRole('list', { name: 'Images' });
    expect(
      within(grid)
        .getAllByRole('link')
        .map((link) => link.getAttribute('aria-label')),
    ).toEqual(['Image 3', 'Image 1']);
    expect(within(grid).getByRole('link', { name: 'Image 3' })).toHaveAttribute(
      'href',
      `/items/${image(3).id}?in=unsorted`,
    );
    expect(screen.queryByRole('button', { name: 'More actions for this collection' })).not.toBeInTheDocument();
  });

  it('CORE-COL-8: says when everything is sorted', async () => {
    signedIn();
    fakeContent({ images: [image(1)], collections: [collection(1, 'Skies', [image(1).id])] });
    renderApp('/collections/unsorted');

    expect(await screen.findByText('Every image is in a collection.')).toBeInTheDocument();
  });
});
