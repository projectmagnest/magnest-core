import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const images = Array.from({ length: 3 }, (_, n) => image(n + 1));

function autumn() {
  const one = collection(1, 'Autumn palette', [image(3).id, image(1).id]);
  one.description = 'Colours for the living room.';
  return one;
}

describe('CollectionPage', () => {
  it('CORE-COL-4: name, description, number of images and the grid, newest addition first', async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    expect(await screen.findByRole('heading', { name: 'Autumn palette' })).toBeInTheDocument();
    expect(screen.getByText('Colours for the living room.')).toBeInTheDocument();
    expect(screen.getByText('2 images · newest first')).toBeInTheDocument();
    const grid = await screen.findByRole('list', { name: 'Images' });
    expect(within(grid).getByRole('link', { name: 'Image 3' })).toHaveAttribute(
      'href',
      `/items/${image(3).id}?in=collection&collectionId=${one.id}`,
    );
    expect(within(screen.getByRole('main')).getByRole('link', { name: 'Collections' })).toHaveAttribute(
      'href',
      '/collections',
    );
  });

  it('CORE-COL-4: an empty collection invites to add images', async () => {
    signedIn();
    const empty = collection(1, 'Workshop');
    fakeContent({ collections: [empty] });
    renderApp(`/collections/${empty.id}`);

    expect(await screen.findByText('Nothing here yet. Add images, or drop them here.')).toBeInTheDocument();
  });

  it('CORE-COL-4: a collection of someone else is not found', async () => {
    signedIn();
    fakeContent();
    renderApp(`/collections/${collection(9, 'Theirs').id}`);

    expect(await screen.findByRole('heading', { name: 'Collection not found' })).toBeInTheDocument();
  });

  it('CORE-COL-5: "Edit" changes the name, also only its case, and the description', async () => {
    signedIn();
    const one = autumn();
    const fake = fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Edit' }));
    const dialog = screen.getByRole('dialog', { name: 'Edit collection' });
    await userEvent.clear(within(dialog).getByLabelText('Name'));
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Autumn Palette');
    await userEvent.clear(within(dialog).getByLabelText('Description (optional)'));
    await userEvent.type(within(dialog).getByLabelText('Description (optional)'), 'For the hall.');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByRole('heading', { name: 'Autumn Palette' })).toBeInTheDocument();
    expect(screen.getByText('For the hall.')).toBeInTheDocument();
    expect(fake.bodies('PUT', `/api/v1/collections/${one.id}`)).toEqual([
      { name: 'Autumn Palette', description: 'For the hall.' },
    ]);
  });

  it('CORE-COL-7: "Move to trash" works at once, returns to the list with "Undo"; a taken name gets a number', async () => {
    signedIn();
    const one = autumn();
    const fake = fakeContent({ images, collections: [one] });
    const { router } = renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Move to trash' }));

    expect(
      await screen.findByText('"Autumn palette" moved to the trash. Its images stay in your library.'),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/collections');
    expect(fake.trashedCollections.has(one.id)).toBe(true);
    // Meanwhile the name is given to a new collection.
    fake.collections.push(collection(5, 'Autumn palette'));
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    expect(await screen.findByText('Restored as "Autumn palette 2", because the name was taken.')).toBeInTheDocument();
    expect(fake.trashedCollections.has(one.id)).toBe(false);
  });
});
