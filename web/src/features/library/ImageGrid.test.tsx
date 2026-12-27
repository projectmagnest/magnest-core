import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const images = Array.from({ length: 5 }, (_, n) => image(n + 1));
const ids = images.map((one) => one.id);

async function menuOf(name: string) {
  await userEvent.click(await screen.findByRole('button', { name: `Actions for ${name}` }));
  return screen.getByRole('menu', { name: `Actions for ${name}` });
}

const menuEntries = (menu: HTMLElement) =>
  within(menu)
    .getAllByRole('menuitem')
    .map((item) => item.textContent);

describe('ImageGrid', () => {
  it('CORE-LIB-3: each image has a menu; inside a collection it can also be removed from it', async () => {
    signedIn();
    const skies = collection(1, 'Skies', [ids[0] ?? '']);
    fakeContent({ images, collections: [skies] });
    const { unmount } = renderApp('/');

    expect(menuEntries(await menuOf('Image 1'))).toEqual(['Add to collection', 'Download', 'Select', 'Move to trash']);
    unmount();

    renderApp(`/collections/${skies.id}`);
    expect(menuEntries(await menuOf('Image 1'))).toEqual([
      'Add to collection',
      'Download',
      'Select',
      'Remove from collection',
      'Move to trash',
    ]);
  });

  it('CORE-LIB-3, CORE-ITEM-7: "Move to trash" from the menu says in how many collections it was, and "Undo" brings it back', async () => {
    signedIn();
    const fake = fakeContent({
      images,
      collections: [collection(1, 'Skies', [ids[1] ?? '']), collection(2, 'Blue', [ids[1] ?? ''])],
    });
    renderApp('/');

    await userEvent.click(within(await menuOf('Image 2')).getByRole('menuitem', { name: 'Move to trash' }));

    expect(await screen.findByText('Moved to the trash. It was in 2 collections.')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByRole('link', { name: 'Image 2' })).not.toBeInTheDocument();
    });
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    expect(await screen.findByRole('link', { name: 'Image 2' })).toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/items/restore')).toEqual([{ itemIds: [ids[1]] }]);
  });

  it('CORE-LIB-3, CORE-ITEM-6: "Download" offers the stored file and a conversion', async () => {
    signedIn();
    fakeContent({ images });
    renderApp('/');

    await userEvent.click(within(await menuOf('Image 1')).getByRole('menuitem', { name: 'Download' }));

    const dialog = await screen.findByRole('dialog', { name: 'Download' });
    expect(await within(dialog).findByRole('link', { name: 'As saved (JPEG, 3.2 MB)' })).toHaveAttribute(
      'href',
      `/api/v1/items/${ids[0] ?? ''}/download?format=original`,
    );
    expect(within(dialog).getByRole('link', { name: 'Convert to PNG' })).toBeInTheDocument();
    expect(within(dialog).queryByRole('link', { name: 'Convert to JPEG' })).not.toBeInTheDocument();
  });

  it('CORE-LIB-4: selects with checkboxes, Shift and clicks while selecting; the bar moves them to the trash with one "Undo"', async () => {
    signedIn();
    const fake = fakeContent({ images, collections: [collection(1, 'Skies', [ids[0] ?? ''])] });
    const { router } = renderApp('/');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('checkbox', { name: 'Select Image 1' }));
    await user.keyboard('{Shift>}');
    await user.click(screen.getByRole('checkbox', { name: 'Select Image 3' }));
    await user.keyboard('{/Shift}');
    // While anything is selected, clicking an image selects it instead of opening it.
    await userEvent.click(screen.getByRole('link', { name: 'Image 5' }));
    expect(router.state.location.pathname).toBe('/');

    const bar = screen.getByRole('region', { name: 'Selected images' });
    expect(within(bar).getByText('4 selected')).toBeInTheDocument();
    await userEvent.click(within(bar).getByRole('button', { name: 'Move to trash' }));

    expect(await screen.findByText('4 images moved to the trash. 1 of them was in a collection.')).toBeInTheDocument();
    expect(fake.bodies('POST', '/api/v1/items/trash')).toEqual([{ itemIds: [ids[0], ids[1], ids[2], ids[4]] }]);
    expect(screen.queryByRole('region', { name: 'Selected images' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));
    await waitFor(() => {
      expect(fake.bodies('POST', '/api/v1/items/restore')).toEqual([{ itemIds: [ids[0], ids[1], ids[2], ids[4]] }]);
    });
  });

  it('CORE-LIB-4: "Select" in the menu starts a selection; Escape and the X end it', async () => {
    signedIn();
    fakeContent({ images });
    renderApp('/');

    await userEvent.click(within(await menuOf('Image 2')).getByRole('menuitem', { name: 'Select' }));
    expect(screen.getByRole('checkbox', { name: 'Select Image 2' })).toBeChecked();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('region', { name: 'Selected images' })).not.toBeInTheDocument();

    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Image 2' }));
    await userEvent.click(screen.getByRole('button', { name: 'Clear the selection' }));
    expect(screen.getByRole('checkbox', { name: 'Select Image 2' })).not.toBeChecked();
  });

  it('CORE-LIB-4: "Add to collection" adds the selected images to the chosen collections only', async () => {
    signedIn();
    const skies = collection(1, 'Skies');
    const blue = collection(2, 'Blue');
    const fake = fakeContent({ images, collections: [skies, blue, collection(3, 'Other')] });
    renderApp('/');

    await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Image 1' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Image 2' }));
    await userEvent.click(
      within(screen.getByRole('region', { name: 'Selected images' })).getByRole('button', {
        name: 'Add to collection',
      }),
    );
    const dialog = await screen.findByRole('dialog', { name: 'Add to collection' });
    await userEvent.click(await within(dialog).findByRole('checkbox', { name: 'Skies' }));
    await userEvent.click(within(dialog).getByRole('checkbox', { name: 'Blue' }));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Add to 2 collections' }));

    expect(await screen.findByText('Added to 2 collections.')).toBeInTheDocument();
    const items = [{ itemId: ids[0] }, { itemId: ids[1] }];
    expect(fake.bodies('POST', `/api/v1/collections/${skies.id}/items`)).toEqual([{ items }]);
    expect(fake.bodies('POST', `/api/v1/collections/${blue.id}/items`)).toEqual([{ items }]);
    expect(fake.requests.some((one) => one.path.endsWith('/items/removal'))).toBe(false);
  });

  it('CORE-COL-6: removing selected images from a collection happens at once; "Undo" puts them back where they were', async () => {
    signedIn();
    const skies = collection(1, 'Skies', [ids[0] ?? '', ids[1] ?? '', ids[2] ?? '']);
    const fake = fakeContent({ images, collections: [skies] });
    const addedAt = skies.items[1]?.addedAt;
    renderApp(`/collections/${skies.id}`);

    await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Image 2' }));
    // The bar shows "Add to collection", "Compress" and "Move to trash"; the rest is under "…".
    const bar = screen.getByRole('region', { name: 'Selected images' });
    expect(
      within(bar)
        .getAllByRole('button')
        .map((button) => button.textContent || button.getAttribute('aria-label')),
    ).toEqual([
      'Add to collection',
      'Compress',
      'Move to trash',
      'More actions for the selected images',
      'Clear the selection',
    ]);
    await userEvent.click(within(bar).getByRole('button', { name: 'More actions for the selected images' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Remove from collection' }));

    expect(await screen.findByText('Removed from "Skies".')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByRole('link', { name: 'Image 2' })).not.toBeInTheDocument();
    });
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    expect(await screen.findByRole('link', { name: 'Image 2' })).toBeInTheDocument();
    expect(fake.bodies('POST', `/api/v1/collections/${skies.id}/items`)).toEqual([
      { items: [{ itemId: ids[1], addedAt }] },
    ]);
  });
});
