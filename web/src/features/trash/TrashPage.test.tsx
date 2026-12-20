import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';
import { daysLeft } from './trashDays';

const DAY = 86_400_000;
const inDays = (days: number) => new Date(Date.now() + days * DAY - 60_000).toISOString();

function trashWith() {
  const images = [image(1), image(2), image(3)];
  const autumn = collection(1, 'Autumn palette', [image(3).id]);
  const old = collection(2, 'Old moodboard', [image(1).id, image(2).id]);
  return { images, collections: [autumn, old], autumn, old };
}

describe('TrashPage', () => {
  it('CORE-TRASH-2: images and collections on tabs with numbers, last deleted first, with days left', async () => {
    signedIn();
    const { images, collections, autumn } = trashWith();
    fakeContent({
      images,
      collections,
      trashDays: 14,
      inTrash: [image(1).id, image(2).id, autumn.id],
      purgeAt: { [image(1).id]: inDays(2) },
    });
    renderApp('/trash');

    expect(await screen.findByRole('heading', { name: 'Trash' })).toBeInTheDocument();
    expect(await screen.findByText('Everything here is deleted for good after 14 days.')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: /Images\s*2/ })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tab', { name: /Collections\s*1/ })).toBeInTheDocument();

    const grid = await screen.findByRole('list', { name: 'Images' });
    const links = within(grid).getAllByRole('link');
    expect(links.map((link) => link.getAttribute('aria-label') ?? link.textContent)).toEqual(['Image 2', 'Image 1']);
    expect(links[0]).toHaveAttribute('href', `/trash/items/${image(2).id}`);
    expect(within(grid).getByText('14 days left')).toBeInTheDocument();
    expect(within(grid).getByText('2 days left').className).toMatch(/soon/);

    await userEvent.click(screen.getByRole('tab', { name: /Collections/ }));
    const list = await screen.findByRole('list', { name: 'Collections' });
    expect(within(list).getByText('Autumn palette')).toBeInTheDocument();
    expect(within(list).getByText(/1 image ·/)).toBeInTheDocument();
  });

  it('CORE-TRASH-2: an empty trash says what it is for and has no "Empty trash"', async () => {
    signedIn();
    fakeContent({ images: [image(1)] });
    renderApp('/trash');

    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
    expect(
      screen.getByText('Images and collections you delete wait here, so that you can change your mind.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Empty trash' })).not.toBeInTheDocument();
  });

  it('CORE-TRASH-2: the trash is reached from the side menu', async () => {
    signedIn();
    fakeContent();
    renderApp('/');

    const menu = await screen.findByRole('navigation', { name: 'Main' });
    expect(within(menu).getByRole('link', { name: 'Trash' })).toHaveAttribute('href', '/trash');
  });

  it('CORE-TRASH-3: a restored image says the collections it went back to', async () => {
    signedIn();
    const { images, collections, autumn } = trashWith();
    const fake = fakeContent({ images, collections, inTrash: [image(3).id] });
    renderApp('/trash');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Actions for Image 3' }));
    await user.click(screen.getByRole('menuitem', { name: 'Restore' }));

    expect(await screen.findByText(`Restored to ${autumn.name}.`)).toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/items/restore')).toEqual([{ itemIds: [image(3).id] }]);
    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Open' }));
    expect(await screen.findByRole('textbox', { name: 'Title' })).toBeInTheDocument();
  });

  it('CORE-TRASH-3: an image in no collection goes back to Unsorted; several are counted', async () => {
    signedIn();
    const fake = fakeContent({
      images: [image(1), image(2), image(3)],
      inTrash: [image(1).id, image(2).id, image(3).id],
    });
    renderApp('/trash');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Actions for Image 3' }));
    await user.click(screen.getByRole('menuitem', { name: 'Restore' }));
    expect(await screen.findByText('Restored to Unsorted.')).toBeInTheDocument();

    await user.click(await screen.findByRole('checkbox', { name: 'Select Image 2' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select Image 1' }));
    const bar = screen.getByRole('region', { name: 'Selected images' });
    await user.click(within(bar).getByRole('button', { name: 'Restore' }));

    expect(await screen.findByText('2 images restored.')).toBeInTheDocument();
    expect(fake.trashedItems.size).toBe(0);
  });

  it('CORE-TRASH-3: a restored collection keeps its images; a taken name is numbered', async () => {
    signedIn();
    const { images, old } = trashWith();
    const again = collection(3, 'Old moodboard');
    fakeContent({ images, collections: [old, again], inTrash: [old.id] });
    renderApp('/trash?tab=collections');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Restore Old moodboard' }));

    expect(await screen.findByText('Restored as "Old moodboard 2", because the name was taken.')).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
  });

  it('CORE-TRASH-4: deleting images forever asks first and says it cannot be undone', async () => {
    signedIn();
    const fake = fakeContent({ images: [image(1), image(2)], inTrash: [image(1).id, image(2).id] });
    renderApp('/trash');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('checkbox', { name: 'Select Image 1' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select Image 2' }));
    const bar = screen.getByRole('region', { name: 'Selected images' });
    await user.click(within(bar).getByRole('button', { name: 'Delete forever' }));

    const dialog = await screen.findByRole('dialog', { name: 'Delete 2 images forever?' });
    expect(within(dialog).getByText('They cannot be restored. Copies that others saved stay.')).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(fake.bodies('POST', '/api/v1/trash/items/deletion')).toEqual([]);

    await user.click(within(bar).getByRole('button', { name: 'Delete forever' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete forever' }));

    expect(await screen.findByText('2 images deleted forever.')).toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/trash/items/deletion')).toEqual([
      { itemIds: expect.arrayContaining([image(1).id, image(2).id]) as unknown },
    ]);
    expect(fake.images).toEqual([]);
  });

  it('CORE-TRASH-4: deleting a collection forever keeps its images', async () => {
    signedIn();
    const { images, old } = trashWith();
    const fake = fakeContent({ images, collections: [old], inTrash: [old.id] });
    renderApp('/trash?tab=collections');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Delete Old moodboard forever' }));
    const dialog = await screen.findByRole('dialog', { name: 'Delete "Old moodboard" forever?' });
    expect(
      within(dialog).getByText('The collection cannot be restored. Its images stay in your library.'),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Delete forever' }));

    expect(await screen.findByText('"Old moodboard" deleted forever.')).toBeInTheDocument();
    expect(fake.collections).toEqual([]);
    expect(fake.images).toHaveLength(3);
  });

  it('CORE-TRASH-4: "Empty trash" names what goes and deletes both tabs', async () => {
    signedIn();
    const { images, collections, old } = trashWith();
    const fake = fakeContent({ images, collections, inTrash: [image(1).id, image(2).id, old.id] });
    renderApp('/trash');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Empty trash' }));
    const dialog = await screen.findByRole('dialog', { name: 'Empty the trash?' });
    expect(
      within(dialog).getByText('2 images and 1 collection are deleted forever. They cannot be restored.'),
    ).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Empty trash' }));

    expect(await screen.findByRole('heading', { name: 'The trash is empty' })).toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/trash/emptying')).toHaveLength(1);
  });

  it('a failed deletion keeps the dialog open with a message', async () => {
    signedIn();
    fakeContent({ images: [image(1)], inTrash: [image(1).id] });
    server.use(http.post('*/api/v1/trash/emptying', () => HttpResponse.error()));
    renderApp('/trash');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Empty trash' }));
    const dialog = await screen.findByRole('dialog', { name: 'Empty the trash?' });
    await user.click(within(dialog).getByRole('button', { name: 'Empty trash' }));

    expect(await within(dialog).findByText('That did not work. Try again.')).toBeInTheDocument();
  });

  it('a trash that cannot be loaded says so', async () => {
    signedIn();
    fakeContent();
    server.use(http.get('*/api/v1/trash', () => HttpResponse.error()));
    renderApp('/trash');

    expect(await screen.findByText('The trash could not be loaded.')).toBeInTheDocument();
  });
});

describe('daysLeft', () => {
  it('CORE-TRASH-2: whole days rounded up, never below one', () => {
    const now = Date.UTC(2026, 11, 20, 12);
    const at = (ms: number) => new Date(now + ms).toISOString();
    expect(daysLeft(at(30 * DAY), now)).toBe(30);
    expect(daysLeft(at(29 * DAY + 1), now)).toBe(30);
    expect(daysLeft(at(DAY), now)).toBe(1);
    expect(daysLeft(at(-5 * 60_000), now)).toBe(1);
  });
});
