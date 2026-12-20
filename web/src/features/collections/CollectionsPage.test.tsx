import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const images = Array.from({ length: 8 }, (_, n) => image(n + 1));
const id = (n: number) => image(n).id;

describe('CollectionsPage', () => {
  afterEach(() => {
    localStorage.clear();
  });

  it('CORE-COL-1: Unsorted first, then the collections, as large entries with counts and up to six images', async () => {
    signedIn();
    fakeContent({
      images,
      collections: [
        collection(1, 'Skies', [id(1), id(2), id(3), id(4), id(5), id(6), id(7)]),
        collection(2, 'Workshop'),
      ],
    });
    renderApp('/collections');

    expect(await screen.findByText('2 collections')).toBeInTheDocument();
    const entries = await screen.findAllByRole('region');
    expect(entries.map((entry) => within(entry).getByRole('heading').textContent)).toEqual([
      'Unsorted',
      'Skies',
      'Workshop',
    ]);
    const [unsorted, skies, workshop] = entries;
    await waitFor(() => {
      expect(within(unsorted ?? document.body).getByText('1 image')).toBeInTheDocument();
    });
    expect(within(skies ?? document.body).getByText('7 images')).toBeInTheDocument();
    expect(skies?.querySelectorAll('img')).toHaveLength(6);
    expect(within(workshop ?? document.body).getByText('Empty')).toBeInTheDocument();
    expect(
      within(workshop ?? document.body).getByText('Nothing here yet. Add images, or drop them here.'),
    ).toBeInTheDocument();
  });

  it('CORE-COL-1: switches to tiles, and the browser remembers the view', async () => {
    signedIn();
    fakeContent({ images, collections: [collection(1, 'Skies', [id(1), id(2), id(3), id(4)])] });
    const first = renderApp('/collections');

    expect(await screen.findByRole('radio', { name: 'Large entries' })).toHaveAttribute('aria-checked', 'true');
    await userEvent.click(screen.getByRole('radio', { name: 'Tiles' }));
    const tile = await screen.findByRole('link', { name: 'Skies' });
    expect(tile.querySelectorAll('img')).toHaveLength(4);
    first.unmount();

    renderApp('/collections');
    expect(await screen.findByRole('radio', { name: 'Tiles' })).toHaveAttribute('aria-checked', 'true');
  });

  it('CORE-COL-2, CORE-COL-3: creates a collection by name; a taken name is shown at the field and the text stays', async () => {
    signedIn();
    const fake = fakeContent({ collections: [collection(1, 'Night skies')] });
    renderApp('/collections');

    await userEvent.click(await screen.findByRole('button', { name: 'New collection' }));
    const dialog = screen.getByRole('dialog', { name: 'New collection' });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create collection' }));
    expect(within(dialog).getByText('Enter a name.')).toBeInTheDocument();

    await userEvent.type(within(dialog).getByLabelText('Name'), 'night skies');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create collection' }));
    expect(await within(dialog).findByText('You already have a collection called "night skies".')).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Name')).toHaveValue('night skies');

    await userEvent.clear(within(dialog).getByLabelText('Name'));
    await userEvent.type(within(dialog).getByLabelText('Name'), '  Autumn palette ');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create collection' }));

    expect(await screen.findByRole('link', { name: 'Autumn palette' })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/collections').at(-1)).toEqual({ name: '  Autumn palette ' });
  });
});
