import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { problem, signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const images = [image(3), image(2), image(1)];
const [third, second, first] = images.map((one) => one.id);
const item = (id: string | undefined, query = 'in=library') => `/items/${id ?? ''}?${query}`;

describe('ItemPage', () => {
  it('CORE-ITEM-1, CORE-ITEM-5: shows the image with its details; the stored file, the preview if the browser cannot show it', async () => {
    signedIn();
    fakeContent({
      images,
      details: { [second ?? '']: { description: 'For the hall.', sourceUrl: 'https://photos.example/a/b' } },
    });
    renderApp(item(second));

    const picture = await screen.findByRole('img', { name: 'Image 2' });
    expect(picture).toHaveAttribute('src', `/api/v1/items/${second ?? ''}/file`);
    expect(screen.getByLabelText('Title')).toHaveValue('Image 2');
    expect(screen.getByLabelText('Description')).toHaveValue('For the hall.');
    expect(screen.getByText('800 × 600 px')).toBeInTheDocument();
    expect(screen.getByText('JPEG')).toBeInTheDocument();
    expect(screen.getByText('3.2 MB')).toBeInTheDocument();
    expect(screen.getByText('14 Dec 2026')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'photos.example' })).toHaveAttribute('href', 'https://photos.example/a/b');

    fireEvent.error(picture);
    expect(screen.getByRole('img', { name: 'Image 2' })).toHaveAttribute(
      'src',
      `/api/v1/items/${second ?? ''}/preview/medium`,
    );
  });

  it('CORE-ITEM-5, EXT-IMG-5: an image the extension saved as a screenshot is marked "Screenshot"', async () => {
    signedIn();
    fakeContent({ images, details: { [second ?? '']: { screenshot: true } } });
    renderApp(item(second));

    expect(await screen.findByText('Screenshot')).toBeInTheDocument();
    expect(screen.getByText(/JPEG/)).toBeInTheDocument();
  });

  it('CORE-ITEM-5, MOB-IMG-4: a screenshot shared from a phone names the app it was taken in', async () => {
    signedIn();
    fakeContent({ images, details: { [second ?? '']: { screenshot: true, screenshotApp: 'Instagram' } } });
    renderApp(item(second));

    expect(await screen.findByText('Screenshot from Instagram')).toBeInTheDocument();
    expect(screen.queryByText('Screenshot')).not.toBeInTheDocument();
  });

  it('CORE-ITEM-5: other images are not marked', async () => {
    signedIn();
    fakeContent({ images });
    renderApp(item(second));

    await screen.findByText('800 × 600 px');
    expect(screen.queryByText('Screenshot')).not.toBeInTheDocument();
  });

  it('CORE-ITEM-1: a click shows the full size; Escape returns', async () => {
    signedIn();
    fakeContent({ images });
    renderApp(item(second));

    await userEvent.click(await screen.findByRole('button', { name: 'Show in full size' }));
    expect(screen.getByRole('dialog', { name: 'Show in full size' })).toBeInTheDocument();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog', { name: 'Show in full size' })).not.toBeInTheDocument();
  });

  it('CORE-ITEM-1: an image that is not there, or not the user\'s, is "not found"', async () => {
    signedIn();
    fakeContent({ images });
    renderApp(item(image(9).id));

    expect(await screen.findByRole('heading', { name: 'Image not found' })).toBeInTheDocument();
    expect(screen.getByText('It does not exist, or it is not yours.')).toBeInTheDocument();
  });

  it('CORE-ITEM-2: buttons and arrow keys move in the order of the grid it came from; Escape returns to it', async () => {
    signedIn();
    const skies = collection(1, 'Skies', [first ?? '', third ?? '']);
    fakeContent({ images, collections: [skies] });
    const { router } = renderApp(item(first, `in=collection&collectionId=${skies.id}`));

    await screen.findByRole('img', { name: 'Image 1' });
    // The link at the top names the grid.
    expect(await screen.findAllByRole('link', { name: 'Skies' })).not.toHaveLength(0);
    expect(screen.getByRole('button', { name: 'Previous image' })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Next image' }));
    await waitFor(() => {
      expect(router.state.location.pathname).toBe(`/items/${third ?? ''}`);
    });
    expect(router.state.location.search).toBe(`?in=collection&collectionId=${skies.id}`);

    await screen.findByRole('img', { name: 'Image 3' });
    await userEvent.keyboard('{ArrowLeft}');
    await waitFor(() => {
      expect(router.state.location.pathname).toBe(`/items/${first ?? ''}`);
    });
    await screen.findByRole('img', { name: 'Image 1' });
    await userEvent.keyboard('{Escape}');
    await waitFor(() => {
      expect(router.state.location.pathname).toBe(`/collections/${skies.id}`);
    });
  });

  it('CORE-ITEM-3: title and description are saved when the field is left, with a short "Saved"', async () => {
    signedIn();
    const fake = fakeContent({ images: [image(1, { title: null })] });
    renderApp(item(image(1).id));

    const title = await screen.findByRole('textbox', { name: 'Title' });
    expect(title).toHaveAttribute('placeholder', 'Add a title');
    expect(screen.getByLabelText('Description')).toHaveAttribute('placeholder', 'Add a description');
    await userEvent.type(title, 'Snowy peaks');
    await userEvent.click(screen.getByLabelText('Description'));
    await userEvent.type(screen.getByLabelText('Description'), 'Ask about the print size.');
    await userEvent.tab();

    expect(await screen.findByText('Saved', { selector: 'p' })).toBeInTheDocument();
    expect(fake.bodies('PUT', `/api/v1/items/${image(1).id}/details`)).toEqual([
      { title: 'Snowy peaks', description: '' },
      { title: 'Snowy peaks', description: 'Ask about the print size.' },
    ]);
  });

  it('CORE-ITEM-3: if saving fails, the text stays with a message', async () => {
    signedIn();
    fakeContent({ images });
    server.use(
      http.put('*/api/v1/items/:id/details', () => HttpResponse.json(problem(500, 'server.error'), { status: 500 })),
    );
    renderApp(item(second));

    const title = await screen.findByRole('textbox', { name: 'Title' });
    await userEvent.clear(title);
    await userEvent.type(title, 'New name');
    await userEvent.tab();

    expect(await screen.findByRole('alert')).toHaveTextContent('Not saved. Try again.');
    expect(title).toHaveValue('New name');
  });

  it('CORE-ITEM-4: lists the collections; one is removed with "Undo", another added from the list at once', async () => {
    signedIn();
    const skies = collection(1, 'Skies', [second ?? '']);
    const blue = collection(2, 'Blue');
    const fake = fakeContent({ images, collections: [skies, blue] });
    renderApp(item(second));

    const chips = await screen.findByRole('list');
    expect(within(chips).getByRole('link', { name: 'Skies' })).toHaveAttribute('href', `/collections/${skies.id}`);
    await userEvent.click(screen.getByRole('button', { name: 'Remove from Skies' }));
    expect(await screen.findByText('Removed from "Skies".')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: '+ Add to collection' }));
    const choices = await screen.findByRole('group', { name: 'Choose collections' });
    await userEvent.click(await within(choices).findByRole('checkbox', { name: 'Blue' }));

    await waitFor(() => {
      expect(fake.bodies('POST', `/api/v1/collections/${blue.id}/items`)).toEqual([{ items: [{ itemId: second }] }]);
    });
    expect(within(choices).getByRole('checkbox', { name: 'Blue' })).toBeChecked();
  });

  it('CORE-ITEM-4: a new collection is created from the list and the image goes into it', async () => {
    signedIn();
    const fake = fakeContent({ images });
    renderApp(item(second));

    await userEvent.click(await screen.findByRole('button', { name: '+ Add to collection' }));
    await userEvent.click(screen.getByRole('button', { name: '+ New collection' }));
    await userEvent.type(screen.getByLabelText('Name'), 'Mountains');
    await userEvent.click(screen.getByRole('button', { name: 'Create' }));

    await waitFor(() => {
      expect(fake.bodies('POST', /\/api\/v1\/collections\/[^/]+\/items$/)).toEqual([{ items: [{ itemId: second }] }]);
    });
    expect(fake.bodies('POST', '/api/v1/collections')).toEqual([{ name: 'Mountains' }]);
  });

  it('CORE-ITEM-6: downloads as stored or converted; an animated image only as stored', async () => {
    signedIn();
    fakeContent({ images: [image(1, { format: 'png' }), image(2, { format: 'gif', animated: true })] });
    const { unmount } = renderApp(item(image(1).id));

    await userEvent.click(await screen.findByRole('button', { name: 'Download' }));
    expect(screen.getByRole('link', { name: 'As saved (PNG, 3.2 MB)' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Convert to JPEG' })).toHaveAttribute(
      'href',
      `/api/v1/items/${image(1).id}/download?format=jpeg`,
    );
    expect(screen.queryByRole('link', { name: 'Convert to PNG' })).not.toBeInTheDocument();
    unmount();

    renderApp(item(image(2).id));
    await userEvent.click(await screen.findByRole('button', { name: 'Download' }));
    expect(screen.getByRole('link', { name: 'As saved (GIF, 3.2 MB)' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Convert/ })).not.toBeInTheDocument();
  });

  it('CORE-ITEM-7: "Move to trash" shows the next image and says in how many collections it was; "Undo" returns', async () => {
    signedIn();
    const fake = fakeContent({ images, collections: [collection(1, 'Skies', [second ?? ''])] });
    const { router } = renderApp(item(second));

    await userEvent.click(await screen.findByRole('button', { name: 'Move to trash' }));

    expect(await screen.findByText('Moved to the trash. It was in 1 collection.')).toBeInTheDocument();
    await waitFor(() => {
      expect(router.state.location.pathname).toBe(`/items/${first ?? ''}`);
    });
    expect(fake.trashedItems.has(second ?? '')).toBe(true);
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    await waitFor(() => {
      expect(router.state.location.pathname).toBe(`/items/${second ?? ''}`);
    });
    expect(fake.trashedItems.has(second ?? '')).toBe(false);
  });
});
