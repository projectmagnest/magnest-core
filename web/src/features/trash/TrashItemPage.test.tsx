import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

describe('TrashItemPage', () => {
  it('CORE-TRASH-2: one image with its days left, dates, the collections it was in, and no editing', async () => {
    signedIn();
    const autumn = collection(1, 'Autumn palette', [image(1).id]);
    fakeContent({
      images: [image(1)],
      collections: [autumn],
      inTrash: [image(1).id],
      purgeAt: { [image(1).id]: new Date(Date.now() + 2.5 * 86_400_000).toISOString() },
    });
    renderApp(`/trash/items/${image(1).id}`);

    expect(await screen.findByRole('heading', { name: 'Image 1' })).toBeInTheDocument();
    expect(screen.getByText('In the trash, 3 days left')).toBeInTheDocument();
    expect(screen.getByText('Restore the image to edit or download it.')).toBeInTheDocument();
    expect(screen.getByText('Was in').nextElementSibling).toHaveTextContent('Autumn palette');
    expect(screen.getByText('Moved to the trash')).toBeInTheDocument();
    expect(screen.getByText('Deleted for good')).toBeInTheDocument();
    expect(screen.getByRole('img', { name: 'Image 1' })).toHaveAttribute(
      'src',
      `/api/v1/trash/items/${image(1).id}/preview/medium`,
    );
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Download' })).not.toBeInTheDocument();
    expect(within(screen.getByRole('main')).getByRole('link', { name: 'Trash' })).toHaveAttribute('href', '/trash');
  });

  it('CORE-TRASH-3: "Restore" puts it back and returns to the trash', async () => {
    signedIn();
    const fake = fakeContent({ images: [image(1)], inTrash: [image(1).id] });
    renderApp(`/trash/items/${image(1).id}`);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Restore' }));

    expect(await screen.findByText('Restored to Unsorted.')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
    expect(fake.trashedItems.size).toBe(0);
  });

  it('CORE-TRASH-4: "Delete forever" asks, deletes and returns to the trash', async () => {
    signedIn();
    const fake = fakeContent({ images: [image(1)], inTrash: [image(1).id] });
    renderApp(`/trash/items/${image(1).id}`);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Delete forever' }));
    const dialog = await screen.findByRole('dialog', { name: 'Delete this image forever?' });
    expect(within(dialog).getByText('It cannot be restored. Copies that others saved stay.')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Delete forever' }));

    expect(await screen.findByText('Deleted forever.')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
    expect(fake.images).toEqual([]);
  });

  it('an image that is not in the trash is not found', async () => {
    signedIn();
    fakeContent({ images: [image(1)] });
    renderApp(`/trash/items/${image(1).id}`);

    expect(await screen.findByRole('heading', { name: 'Image not found' })).toBeInTheDocument();
    expect(screen.getByText('It is not in your trash any more.')).toBeInTheDocument();
  });
});
