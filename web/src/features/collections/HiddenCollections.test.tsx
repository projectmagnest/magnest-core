import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, hidden, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const images = Array.from({ length: 4 }, (_, n) => image(n + 1));

/** "Memes" holds images 1 and 2; image 2 is also in "Skies". */
function setUp({ memesHidden = false } = {}) {
  const memes = collection(1, 'Memes', [image(2).id, image(1).id]);
  const skies = collection(2, 'Skies', [image(2).id]);
  return { memes: memesHidden ? hidden(memes) : memes, skies };
}

async function libraryNames() {
  const grid = await screen.findByRole('list', { name: 'Images' });
  return within(grid)
    .getAllByRole('link')
    .map((link) => link.getAttribute('aria-label'))
    .sort();
}

describe('hidden collections', () => {
  it('CORE-HID-1, CORE-HID-4: "Hide from library" works at once, counts only images that left, and "Undo" shows it again', async () => {
    signedIn();
    const { memes, skies } = setUp();
    const fake = fakeContent({ images, collections: [memes, skies] });
    const { router } = renderApp(`/collections/${memes.id}`);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await user.click(screen.getByRole('menuitem', { name: 'Hide from library' }));

    expect(await screen.findByText('"Memes" is hidden. 1 image left the library.')).toBeInTheDocument();
    expect(await screen.findByText('Hidden', { selector: 'h1 *' })).toBeInTheDocument();
    expect(fake.collections.find((one) => one.id === memes.id)?.hidden).toBe(true);

    await router.navigate('/');
    await waitFor(async () => {
      expect(await libraryNames()).toEqual(['Image 2', 'Image 3', 'Image 4']);
    });

    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(async () => {
      expect(await libraryNames()).toEqual(['Image 1', 'Image 2', 'Image 3', 'Image 4']);
    });
    expect(fake.collections.find((one) => one.id === memes.id)?.hidden).toBe(false);
  });

  it('CORE-HID-1, CORE-HID-3: the list marks a hidden collection with the label and dimmed images, and its menu hides or shows', async () => {
    signedIn();
    const { memes, skies } = setUp({ memesHidden: true });
    fakeContent({ images, collections: [memes, skies] });
    renderApp('/collections');
    const user = userEvent.setup();

    const entry = (await screen.findByRole('heading', { name: /^Memes/ })).closest('section') ?? document.body;
    expect(within(entry).getByText('Hidden')).toBeInTheDocument();
    expect(entry.querySelector('[aria-hidden="true"][class*="dimmed"]')).not.toBeNull();
    const skiesEntry = screen.getByRole('heading', { name: 'Skies' }).closest('section') ?? document.body;
    expect(within(skiesEntry).queryByText('Hidden')).not.toBeInTheDocument();

    await user.click(within(entry).getByRole('button', { name: 'More actions for Memes' }));
    await user.click(screen.getByRole('menuitem', { name: 'Show in library' }));
    expect(await screen.findByText('"Memes" is shown in the library again, with 1 image.')).toBeInTheDocument();
    await waitFor(() => {
      expect(within(entry).queryByText('Hidden')).not.toBeInTheDocument();
    });

    // The tiles view keeps the label too.
    await user.click(within(entry).getByRole('button', { name: 'More actions for Memes' }));
    await user.click(screen.getByRole('menuitem', { name: 'Hide from library' }));
    await user.click(screen.getByRole('radio', { name: 'Tiles' }));
    expect(await screen.findByRole('link', { name: 'Memes Hidden' })).toBeInTheDocument();
  });

  it('CORE-HID-2, CORE-HID-3: a hidden collection says so under its name and "Show in library" brings its images back', async () => {
    signedIn();
    const { memes, skies } = setUp({ memesHidden: true });
    fakeContent({ images, collections: [memes, skies] });
    renderApp(`/collections/${memes.id}`);
    const user = userEvent.setup();

    expect(await screen.findByText('Hidden from the library. Its images are only shown here.')).toBeInTheDocument();
    // Inside a hidden collection everything works as usual.
    expect(await libraryNames()).toEqual(['Image 1', 'Image 2']);
    await user.click(screen.getByRole('button', { name: 'More actions for this collection' }));
    expect(screen.getByRole('menuitem', { name: 'Show in library' })).toBeInTheDocument();
    await user.keyboard('{Escape}');

    await user.click(screen.getByRole('button', { name: 'Show in library' }));
    expect(await screen.findByText('"Memes" is shown in the library again, with 1 image.')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByText('Hidden from the library. Its images are only shown here.')).not.toBeInTheDocument();
    });
  });

  it('CORE-HID-6: "Move to trash" on a hidden collection asks first; with its images, "Undo" brings back both', async () => {
    signedIn();
    const { memes, skies } = setUp({ memesHidden: true });
    const fake = fakeContent({ images, collections: [memes, skies] });
    renderApp(`/collections/${memes.id}`);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await user.click(screen.getByRole('menuitem', { name: 'Move to trash' }));
    const dialog = await screen.findByRole('dialog', { name: 'Move "Memes" to the trash?' });
    expect(
      await within(dialog).findByText(
        '1 of its images is in no other collection. It would go to Unsorted and appear in your library.',
      ),
    ).toBeInTheDocument();
    const box = within(dialog).getByRole('checkbox', { name: 'Also move this image to the trash' });
    expect(box).not.toBeChecked();
    expect(box).toHaveAccessibleDescription('The 1 image that is also in other collections stays where it is.');
    await user.click(box);
    await user.click(within(dialog).getByRole('button', { name: 'Move to trash' }));

    expect(await screen.findByText('"Memes" and 1 image moved to the trash.')).toBeInTheDocument();
    expect(fake.trashedCollections.has(memes.id)).toBe(true);
    expect([...fake.trashedItems]).toEqual([image(1).id]);

    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(() => {
      expect(fake.trashedCollections.has(memes.id)).toBe(false);
    });
    expect(fake.trashedItems.size).toBe(0);
    expect(fake.collections.find((one) => one.id === memes.id)?.hidden).toBe(true);
  });

  it('CORE-HID-6: without its images they go to Unsorted, and a collection that is shown goes without a question', async () => {
    signedIn();
    const { memes, skies } = setUp({ memesHidden: true });
    const fake = fakeContent({ images, collections: [memes, skies] });
    const { router } = renderApp(`/collections/${memes.id}`);
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await user.click(screen.getByRole('menuitem', { name: 'Move to trash' }));
    const dialog = await screen.findByRole('dialog', { name: 'Move "Memes" to the trash?' });
    await within(dialog).findByRole('checkbox');
    await user.click(within(dialog).getByRole('button', { name: 'Move to trash' }));
    expect(
      await screen.findByText('"Memes" moved to the trash. 1 image is now in Unsorted and your library.'),
    ).toBeInTheDocument();
    expect(fake.trashedItems.size).toBe(0);

    await router.navigate(`/collections/${skies.id}`);
    await user.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await user.click(screen.getByRole('menuitem', { name: 'Move to trash' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(await screen.findByText('"Skies" moved to the trash. Its images stay in your library.')).toBeInTheDocument();
  });

  it('CORE-HID-6: the trash page shows a hidden collection with the label and restores it with its images', async () => {
    signedIn();
    const { memes, skies } = setUp({ memesHidden: true });
    const fake = fakeContent({ images, collections: [memes, skies] });
    const { router } = renderApp(`/collections/${memes.id}`);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await user.click(screen.getByRole('menuitem', { name: 'Move to trash' }));
    const dialog = await screen.findByRole('dialog', { name: 'Move "Memes" to the trash?' });
    await user.click(await within(dialog).findByRole('checkbox'));
    await user.click(within(dialog).getByRole('button', { name: 'Move to trash' }));
    await screen.findByText('"Memes" and 1 image moved to the trash.');

    await router.navigate('/trash?tab=collections');
    const list = await screen.findByRole('list', { name: 'Collections' });
    await within(list).findByText('Memes');
    expect(within(list).getByText('Hidden')).toBeInTheDocument();
    await user.click(within(list).getByRole('button', { name: 'Restore Memes' }));

    expect(await screen.findByText('"Memes" restored.')).toBeInTheDocument();
    expect(fake.trashedItems.size).toBe(0);
    expect(
      fake.requests
        .find((request) => request.path === `/api/v1/collections/${memes.id}/restore`)
        ?.query.get('withImages'),
    ).toBe('true');
  });
});
