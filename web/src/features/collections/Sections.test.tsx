import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, image, withSections } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const images = Array.from({ length: 6 }, (_, n) => image(n + 1));

/** "Autumn palette" with six images: two in Leaves, one in Hills, three in no section. */
function autumn() {
  const one = collection(1, 'Autumn palette', images.map((entry) => entry.id).reverse());
  return withSections(one, [
    { name: 'Leaves', itemIds: [image(6).id, image(5).id] },
    { name: 'Hills', itemIds: [image(4).id] },
  ]);
}

const sectionOf = (one: ReturnType<typeof autumn>, itemId: string) =>
  one.items.find((entry) => entry.itemId === itemId)?.sectionId ?? null;

describe('sections', () => {
  it('CORE-SEC-1, CORE-SEC-2: cards with newest image, name and count, newest addition first; then the images in no section', async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    expect(await screen.findByText('6 images · 2 sections')).toBeInTheDocument();
    const cards = await screen.findByRole('list', { name: 'Sections' });
    const links = await within(cards).findAllByRole('link');
    expect(links.map((link) => link.textContent)).toEqual(['Leaves2 images', 'Hills1 image']);
    expect(links[0]).toHaveAttribute('href', `/collections/${one.id}/sections/${one.sections[0]?.id ?? ''}`);
    expect(within(cards).getByRole('button', { name: 'New section' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Not in a section · 3 images' })).toBeInTheDocument();
    const grid = await screen.findByRole('list', { name: 'Images' });
    expect(
      within(grid)
        .getAllByRole('link')
        .map((link) => link.getAttribute('aria-label'))
        // Masonry columns: the DOM order is per column, so only which images are shown is checked here.
        .sort(),
    ).toEqual(['Image 1', 'Image 2', 'Image 3']);
    expect(within(grid).getByRole('link', { name: 'Image 3' })).toHaveAttribute(
      'href',
      `/items/${image(3).id}?in=outside-sections&collectionId=${one.id}`,
    );
  });

  it('CORE-SEC-1: two rows of cards, "Show all 12 sections" opens the rest in place and "Show fewer" folds them', async () => {
    signedIn();
    const one = withSections(
      collection(1, 'Patterns'),
      Array.from({ length: 12 }, (_, n) => ({ name: `Section ${String(n + 1)}` })),
    );
    fakeContent({ collections: [one] });
    renderApp(`/collections/${one.id}`);

    const cards = await screen.findByRole('list', { name: 'Sections' });
    // Four columns where the width is not known (tests): two rows are eight cards.
    await waitFor(() => {
      expect(within(cards).getAllByRole('link')).toHaveLength(8);
    });
    expect(within(cards).queryByRole('button', { name: 'New section' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show all 12 sections' }));
    expect(within(cards).getAllByRole('link')).toHaveLength(12);
    expect(within(cards).getByRole('button', { name: 'New section' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show fewer' }));
    expect(within(cards).getAllByRole('link')).toHaveLength(8);
  });

  it('CORE-SEC-2: when every image is in a section, it says so instead of an empty grid', async () => {
    signedIn();
    const one = withSections(collection(1, 'Sorted', [image(1).id]), [{ name: 'All', itemIds: [image(1).id] }]);
    fakeContent({ images: [image(1)], collections: [one] });
    renderApp(`/collections/${one.id}`);

    expect(await screen.findByText('Every image of this collection is in a section.')).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'Not in a section · 0 images' })).toBeInTheDocument();
  });

  it('CORE-SEC-3: a section shows the collection as the way back, its name, number and images', async () => {
    signedIn();
    const one = autumn();
    const leaves = one.sections[0]?.id ?? '';
    fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}/sections/${leaves}`);

    expect(await screen.findByRole('heading', { name: 'Leaves' })).toBeInTheDocument();
    expect(screen.getByText('2 images · newest first')).toBeInTheDocument();
    expect(await within(screen.getByRole('main')).findByRole('link', { name: 'Autumn palette' })).toHaveAttribute(
      'href',
      `/collections/${one.id}`,
    );
    const grid = await screen.findByRole('list', { name: 'Images' });
    expect(within(grid).getByRole('link', { name: 'Image 6' })).toHaveAttribute(
      'href',
      `/items/${image(6).id}?in=section&collectionId=${one.id}&sectionId=${leaves}`,
    );
  });

  it('CORE-SEC-4: "New section" from the menu asks for a name, points out a taken one and shows the new section', async () => {
    signedIn();
    const one = autumn();
    const fake = fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'More actions for this collection' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'New section' }));
    const dialog = screen.getByRole('dialog', { name: 'New section' });
    expect(within(dialog).getByText('Inside "Autumn palette". Images can be moved into it afterwards.')).toBeVisible();
    await userEvent.type(within(dialog).getByLabelText('Name'), 'leaves');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create section' }));
    expect(await within(dialog).findByText('This collection already has a section called "leaves".')).toBeVisible();

    await userEvent.clear(within(dialog).getByLabelText('Name'));
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Close-ups');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create section' }));

    const cards = screen.getByRole('list', { name: 'Sections' });
    expect(await within(cards).findByRole('link', { name: /Close-ups/ })).toHaveTextContent('Close-ups0 images');
    expect(fake.bodies('POST', `/api/v1/collections/${one.id}/sections`)).toEqual([
      { name: 'leaves' },
      { name: 'Close-ups' },
    ]);
  });

  it('CORE-SEC-5: an image\'s menu moves it to a section with "Undo"; the current one is marked', async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Actions for Image 3' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Move to section' }));
    const choices = screen.getAllByRole('menuitemradio');
    expect(choices.map((choice) => choice.textContent)).toEqual(['Leaves', 'Hills', 'No section (now)']);
    expect(screen.getByRole('menuitemradio', { name: 'No section (now)' })).toHaveAttribute('aria-checked', 'true');
    await userEvent.click(screen.getByRole('menuitemradio', { name: 'Hills' }));

    expect(await screen.findByText('Moved to "Hills".')).toBeInTheDocument();
    expect(sectionOf(one, image(3).id)).toBe(one.sections[1]?.id);
    expect(await screen.findByRole('heading', { name: 'Not in a section · 2 images' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    await waitFor(() => {
      expect(sectionOf(one, image(3).id)).toBeNull();
    });
    expect(await screen.findByRole('heading', { name: 'Not in a section · 3 images' })).toBeInTheDocument();
  });

  it('CORE-SEC-5: the bar for selected images moves them; on a section\'s page "No section" takes them out', async () => {
    signedIn();
    const one = autumn();
    const leaves = one.sections[0]?.id ?? '';
    const fake = fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}/sections/${leaves}`);

    await userEvent.click(await screen.findByRole('checkbox', { name: 'Select Image 6' }));
    await userEvent.click(screen.getByRole('checkbox', { name: 'Select Image 5' }));
    await userEvent.click(screen.getByRole('button', { name: 'Move to section' }));
    expect(screen.getByRole('menuitemradio', { name: 'Leaves (now)' })).toHaveAttribute('aria-checked', 'true');
    await userEvent.click(screen.getByRole('menuitemradio', { name: 'No section' }));

    expect(await screen.findByText('2 images moved to Not in a section.')).toBeInTheDocument();
    expect(fake.bodies('POST', `/api/v1/collections/${one.id}/item-sections`)).toEqual([
      {
        items: [
          { itemId: image(6).id, sectionId: null },
          { itemId: image(5).id, sectionId: null },
        ],
      },
    ]);
    expect(
      await screen.findByText('Nothing here yet. Move images here from the collection, or add images.'),
    ).toBeVisible();
  });

  it('CORE-SEC-5: with many sections the menu lists four and "All 7 sections…" opens every one', async () => {
    signedIn();
    const one = withSections(
      collection(1, 'Patterns', [image(1).id]),
      Array.from({ length: 7 }, (_, n) => ({ name: `Part ${String(n + 1)}` })),
    );
    fakeContent({ images: [image(1)], collections: [one] });
    renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Actions for Image 1' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Move to section' }));
    expect(screen.getAllByRole('menuitemradio')).toHaveLength(5);
    await userEvent.click(screen.getByRole('menuitem', { name: 'All 7 sections…' }));
    const dialog = screen.getByRole('dialog', { name: 'Move to section' });
    expect(within(dialog).getAllByRole('button', { name: /Part|No section/ })).toHaveLength(8);
    await userEvent.click(within(dialog).getByRole('button', { name: 'Part 7' }));

    expect(await screen.findByText('Moved to "Part 7".')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('CORE-SEC-7: "Rename" on a card; the rules for names are those of a new section', async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one] });
    renderApp(`/collections/${one.id}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Actions for the section Hills' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Rename' }));
    const dialog = screen.getByRole('dialog', { name: 'Rename section' });
    await userEvent.clear(within(dialog).getByLabelText('Name'));
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(within(dialog).getByText('Enter a name.')).toBeVisible();
    await userEvent.type(within(dialog).getByLabelText('Name'), 'Mountains');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Save' }));

    const cards = screen.getByRole('list', { name: 'Sections' });
    expect(await within(cards).findByRole('link', { name: /Mountains/ })).toBeInTheDocument();
  });

  it('CORE-SEC-8: "Delete section" works at once, says how many images went back and "Undo" brings it back', async () => {
    signedIn();
    const one = autumn();
    renderWith(one);

    await userEvent.click(await screen.findByRole('button', { name: 'Actions for the section Leaves' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Delete section' }));

    expect(
      await screen.findByText('"Leaves" deleted. Its 2 images are back under Not in a section.'),
    ).toBeInTheDocument();
    expect(await screen.findByRole('heading', { name: 'Not in a section · 5 images' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Undo' }));

    const cards = screen.getByRole('list', { name: 'Sections' });
    expect(await within(cards).findByRole('link', { name: /Leaves/ })).toHaveTextContent('Leaves2 images');
    expect(await screen.findByRole('heading', { name: 'Not in a section · 3 images' })).toBeInTheDocument();
  });

  it("CORE-SEC-8: deleting on the section's page returns to the collection", async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one] });
    const { router } = renderApp(`/collections/${one.id}/sections/${one.sections[1]?.id ?? ''}`);

    await userEvent.click(await screen.findByRole('button', { name: 'More actions for this section' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Delete section' }));

    expect(await screen.findByText('"Hills" deleted. Its 1 image is back under Not in a section.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(`/collections/${one.id}`);
  });

  it("CORE-SEC-6: the item view names the section in the chip, opens it, and the chip's menu moves the image", async () => {
    signedIn();
    const one = autumn();
    fakeContent({ images, collections: [one, collection(2, 'Night skies', [image(6).id])] });
    renderApp(`/items/${image(6).id}`);

    const chip = await screen.findByRole('link', { name: 'Autumn palette › Leaves' });
    expect(chip).toHaveAttribute('href', `/collections/${one.id}/sections/${one.sections[0]?.id ?? ''}`);
    expect(screen.getByRole('link', { name: 'Night skies' })).toBeInTheDocument();
    await userEvent.click(await screen.findByRole('button', { name: 'Actions for Autumn palette › Leaves' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Move to section' }));
    await userEvent.click(screen.getByRole('menuitemradio', { name: 'Hills' }));

    expect(await screen.findByRole('link', { name: 'Autumn palette › Hills' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Actions for Night skies' })).not.toBeInTheDocument();
  });
});

function renderWith(one: ReturnType<typeof autumn>) {
  fakeContent({ images, collections: [one] });
  return renderApp(`/collections/${one.id}`);
}
