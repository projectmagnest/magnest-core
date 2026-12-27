import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { collection, fakeContent, hidden, withSections } from '@/test/content';
import { imageLimits, problem, signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const PNG = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);

/** A PNG by its first bytes; [content] makes files different (the fake server finds duplicates by content). */
const png = (name: string, content = name) => new File([PNG, content], name, { type: 'image/png' });

const user = () => userEvent.setup({ applyAccept: false });

async function choose(files: File[], button = 'Add images') {
  const events = user();
  await events.click(within(screen.getByRole('main')).getAllByRole('button', { name: button })[0] ?? document.body);
  await events.upload(screen.getByLabelText('Choose images'), files);
  return events;
}

function uploads(fake: ReturnType<typeof fakeContent>) {
  return fake.requests.filter((request) => request.method === 'POST' && request.path === '/api/v1/images');
}

/** Sends a browser event with a data or clipboard object, as jsdom cannot build them. */
function send(type: string, data: Record<string, unknown>, target: EventTarget = window) {
  const event = new Event(type, { bubbles: true, cancelable: true });
  for (const [key, value] of Object.entries(data)) Object.defineProperty(event, key, { value });
  act(() => {
    target.dispatchEvent(event);
  });
}

describe('saving images', () => {
  it('CORE-IMG-1, CORE-IMG-2: "Add images" in a collection opens the popup with it selected; "Cancel" saves nothing', async () => {
    signedIn();
    const autumn = collection(1, 'Autumn palette');
    const fake = fakeContent({ collections: [collection(2, 'Night skies'), autumn] });
    renderApp(`/collections/${autumn.id}`);
    await screen.findByRole('heading', { name: 'Autumn palette' });

    const events = await choose([png('peaks.png'), png('circles.png')]);

    const popup = await screen.findByRole('dialog', { name: 'Save 2 images' });
    // Where the browser makes no preview (as here), each file shows with its name and size.
    const thumbs = within(within(popup).getByRole('list', { name: 'Images to save' })).getAllByRole('listitem');
    expect(thumbs.map((thumb) => thumb.textContent)).toEqual(['peaks.png17 B', 'circles.png19 B']);
    await waitFor(() => {
      expect(within(popup).getByRole('radio', { name: /Autumn palette/ })).toBeChecked();
    });
    expect(
      within(within(popup).getByRole('group', { name: 'Collection' }))
        .getAllByRole('radio')
        .map((radio) => radio.closest('label')?.textContent),
    ).toEqual(['Unsorted', 'Autumn paletteYou are here', 'Night skies']);
    expect(within(popup).queryByLabelText(/title/i)).not.toBeInTheDocument();

    await events.click(within(popup).getByRole('button', { name: 'Cancel' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(uploads(fake)).toHaveLength(0);
    expect(fake.bodies('POST', '/api/v1/collections')).toHaveLength(0);
  });

  it('CORE-IMG-5: files that cannot be saved are listed with the reason; the others are saved', async () => {
    signedIn();
    const fake = fakeContent();
    server.use(http.get('*/api/v1/images/limits', () => HttpResponse.json({ ...imageLimits, maxFileSize: 50 })));
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([
      png('sunset.png'),
      new File(['<svg xmlns="http://www.w3.org/2000/svg"/>'], 'logo.svg', { type: 'image/svg+xml' }),
      new File(['anything'], 'IMG_2041.heic'),
      png('panorama.png', 'x'.repeat(100)),
      new File(['%PDF-1.7'], 'notes.pdf'),
    ]);

    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    const alert = within(popup).getByText('4 files cannot be saved').closest('[role="alert"]') ?? popup;
    expect(alert).toHaveTextContent('logo.svg: SVG is not supported, because it can contain scripts');
    expect(alert).toHaveTextContent('IMG_2041.heic: HEIC is not supported, save it as JPEG first');
    expect(alert).toHaveTextContent('panorama.png: 108 B, the limit is 50 B');
    expect(alert).toHaveTextContent('notes.pdf: this format is not supported');

    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    await waitFor(() => {
      expect(uploads(fake).map((request) => request.query.get('fileName'))).toEqual(['sunset.png']);
    });
  });

  it('CORE-IMG-2, CORE-IMG-3: a new collection by name, compressed; a taken name is pointed out and nothing is sent', async () => {
    signedIn();
    const fake = fakeContent({ collections: [collection(2, 'Night skies')], saveMode: 'original' });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([png('owl.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    expect(within(popup).getByRole('radio', { name: 'Unsorted' })).toBeChecked();
    await waitFor(() => {
      expect(within(popup).getByRole('radio', { name: 'Original' })).toHaveAttribute('aria-checked', 'true');
    });
    expect(within(popup).getByText('The file is kept exactly as it is.')).toBeInTheDocument();

    await events.click(within(popup).getByRole('button', { name: '+ New collection' }));
    await events.type(within(popup).getByLabelText('Name of the new collection'), 'night skies');
    await events.click(within(popup).getByRole('button', { name: 'Save' }));
    expect(await within(popup).findByRole('alert')).toHaveTextContent(
      'You already have a collection called "night skies".',
    );
    expect(uploads(fake)).toHaveLength(0);

    await events.clear(within(popup).getByLabelText('Name of the new collection'));
    await events.type(within(popup).getByLabelText('Name of the new collection'), 'Birds');
    await events.click(within(popup).getByRole('radio', { name: 'Compressed' }));
    expect(
      within(popup).getByText('Up to 1024 px on the longest side, 95% quality. The original is not kept.'),
    ).toBeInTheDocument();
    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    await waitFor(() => {
      expect(uploads(fake)).toHaveLength(1);
    });
    const birds = fake.collections.find((one) => one.name === 'Birds');
    expect(uploads(fake)[0]?.query.get('collectionId')).toBe(birds?.id);
    expect(uploads(fake)[0]?.query.get('mode')).toBe('compressed');
    expect(fake.bodies('PUT', '/api/v1/users/me/image-save-mode')).toEqual([{ imageSaveMode: 'compressed' }]);
  });

  it("CORE-IMG-3, CORE-IMG-14: the popup starts on the last choice and names the user's size and quality", async () => {
    signedIn();
    fakeContent({ saveMode: 'compressed', compression: { maxSide: 1280, quality: 90 } });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    await choose([png('owl.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });

    await waitFor(() => {
      expect(within(popup).getByRole('radio', { name: 'Compressed' })).toHaveAttribute('aria-checked', 'true');
    });
    expect(
      within(popup).getByText('Up to 1280 px on the longest side, 90% quality. The original is not kept.'),
    ).toBeInTheDocument();
  });

  it('CORE-IMG-16: while originals are turned off the popup has no switch and saves compressed', async () => {
    signedIn();
    const fake = fakeContent({ saveMode: 'original', alwaysCompress: true });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([png('owl.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });

    expect(
      await within(popup).findByText(
        'This server compresses images: up to 1024 px on the longest side, 95% quality. The original is not kept.',
      ),
    ).toBeInTheDocument();
    expect(within(popup).queryByRole('radio', { name: 'Original' })).not.toBeInTheDocument();
    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    await waitFor(() => {
      expect(uploads(fake)).toHaveLength(1);
    });
    expect(uploads(fake)[0]?.query.get('mode')).toBe('compressed');
    // The user's own last choice stays for when the admin turns the switch off again.
    expect(fake.bodies('PUT', '/api/v1/users/me/image-save-mode')).toEqual([]);
  });

  it('CORE-IMG-6: the panel follows the uploads; saved images appear in the grid at once', async () => {
    signedIn();
    fakeContent();
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([png('peaks.png'), png('circles.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));

    const panel = await screen.findByRole('region', { name: 'Uploads' });
    expect(await within(panel).findByRole('heading', { name: '2 images saved' })).toBeInTheDocument();
    expect(within(panel).getByText('Saved to Unsorted')).toBeInTheDocument();
    const grid = await screen.findByRole('list', { name: 'Images' });
    await waitFor(() => {
      expect(within(grid).getAllByRole('link')).toHaveLength(2);
    });
  });

  it('CORE-IMG-5, CORE-IMG-6: a failed upload shows the reason; a lost connection can be retried', async () => {
    signedIn();
    let attempts = 0;
    fakeContent({
      uploadAnswer: (text) => {
        if (text.endsWith('scan.png'))
          return HttpResponse.json(problem(422, 'storage.image-unreadable'), { status: 422 });
        attempts++;
        return attempts === 1 ? HttpResponse.error() : undefined;
      },
    });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([png('waves.png'), png('scan.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));

    const panel = await screen.findByRole('region', { name: 'Uploads' });
    expect(await within(panel).findByRole('heading', { name: '0 saved, 2 failed' })).toBeInTheDocument();
    expect(within(panel).getByText('Connection lost')).toBeInTheDocument();
    expect(within(panel).getByText('This file is damaged and cannot be read')).toBeInTheDocument();
    expect(within(panel).queryByRole('button', { name: 'Retry scan.png' })).not.toBeInTheDocument();

    await events.click(within(panel).getByRole('button', { name: 'Retry waves.png' }));

    expect(await within(panel).findByRole('heading', { name: '1 saved, 1 failed' })).toBeInTheDocument();
  });

  it('CORE-IMG-7: a duplicate is held back and shown at the end with a link; "Save anyway" saves it', async () => {
    signedIn();
    const fake = fakeContent();
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });
    let events = await choose([png('lake.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));
    const panel = await screen.findByRole('region', { name: 'Uploads' });
    await within(panel).findByRole('heading', { name: '1 image saved' });
    const lake = fake.images[0];

    events = await choose([png('lake copy.png', 'lake.png'), png('forest.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));

    expect(await within(panel).findByRole('heading', { name: 'Already in your library' })).toBeInTheDocument();
    expect(within(panel).getByText('1 new image was saved to Unsorted')).toBeInTheDocument();
    expect(within(panel).getByRole('link', { name: 'Open lake copy.png' })).toHaveAttribute(
      'href',
      `/items/${lake?.id ?? ''}?in=library`,
    );

    await events.click(within(panel).getByRole('button', { name: 'Save anyway' }));

    expect(await within(panel).findByRole('heading', { name: '2 images saved' })).toBeInTheDocument();
    expect(uploads(fake).map((request) => request.query.get('duplicates'))).toEqual([null, null, null, 'save']);
  });

  it('CORE-IMG-1: dropping files shows where to drop them and opens the popup for the collection on screen', async () => {
    signedIn();
    const autumn = collection(1, 'Autumn palette');
    fakeContent({ collections: [autumn] });
    renderApp(`/collections/${autumn.id}`);
    await screen.findByRole('heading', { name: 'Autumn palette' });
    const dataTransfer = { types: ['Files'], files: [png('peaks.png')], dropEffect: 'none' };

    send('dragenter', { dataTransfer });
    expect(screen.getByText('Drop images to add them')).toBeInTheDocument();
    expect(screen.getByText('You choose the collection in the next step.')).toBeInTheDocument();
    send('drop', { dataTransfer });

    expect(screen.queryByText('Drop images to add them')).not.toBeInTheDocument();
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    await waitFor(() => {
      expect(within(popup).getByRole('radio', { name: /Autumn palette/ })).toBeChecked();
    });
  });

  it('CORE-IMG-1: pasting images opens the same popup; pasting text does not', async () => {
    signedIn();
    fakeContent();
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    send('paste', { clipboardData: { files: [] } }, document);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    send('paste', { clipboardData: { files: [png('image.png'), png('image 2.png')] } }, document);

    expect(await screen.findByRole('dialog', { name: 'Save 2 images' })).toBeInTheDocument();
  });
});

describe('"Add images" buttons', () => {
  it('CORE-IMG-1, CORE-IMG-2: each entry of the collections list has one that selects its collection', async () => {
    signedIn();
    const skies = collection(2, 'Night skies');
    fakeContent({ collections: [skies, collection(1, 'Autumn palette')] });
    renderApp('/collections');
    await screen.findByRole('link', { name: 'Night skies' });

    await choose([png('moon.png')], 'Add images to Night skies');

    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    await waitFor(() => {
      expect(within(popup).getByRole('radio', { name: 'Night skies' })).toBeChecked();
    });
    expect(within(popup).queryByText('You are here')).not.toBeInTheDocument();
  });

  it('CORE-IMG-1, CORE-IMG-2: the library has one in its title and one in the empty state; both select Unsorted', async () => {
    signedIn();
    fakeContent({ collections: [collection(1, 'Autumn palette')] });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });
    expect(within(screen.getByRole('main')).getAllByRole('button', { name: 'Add images' })).toHaveLength(2);

    await choose([png('moon.png')]);

    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    expect(within(popup).getByRole('radio', { name: 'Unsorted' })).toBeChecked();
  });

  it("CORE-SEC-9: from a section's page the popup selects its collection and section; another collection has none", async () => {
    signedIn();
    const autumn = withSections(collection(1, 'Autumn palette'), [{ name: 'Leaves' }, { name: 'Hills' }]);
    const leaves = autumn.sections[0]?.id ?? '';
    const fake = fakeContent({ collections: [collection(2, 'Night skies'), autumn] });
    renderApp(`/collections/${autumn.id}/sections/${leaves}`);
    await screen.findByRole('heading', { name: 'Leaves' });

    const events = await choose([png('peaks.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    const section = await within(popup).findByLabelText('Section in Autumn palette');
    expect(section).toHaveValue(leaves);
    expect(
      within(section)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['No section', 'Hills', 'Leaves']); // empty sections: the newest first
    await events.click(within(popup).getByRole('radio', { name: /Night skies/ }));
    expect(within(popup).queryByLabelText(/Section in/)).not.toBeInTheDocument();
    await events.click(within(popup).getByRole('radio', { name: /Autumn palette/ }));
    expect(await within(popup).findByLabelText('Section in Autumn palette')).toHaveValue(leaves);
    await events.selectOptions(within(popup).getByLabelText('Section in Autumn palette'), 'Hills');
    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    await waitFor(() => {
      expect(uploads(fake)).toHaveLength(1);
    });
    expect(uploads(fake)[0]?.query.get('collectionId')).toBe(autumn.id);
    expect(uploads(fake)[0]?.query.get('sectionId')).toBe(autumn.sections[1]?.id);
  });

  it('CORE-SEC-9: in a collection with sections the choice starts with "No section"', async () => {
    signedIn();
    const autumn = withSections(collection(1, 'Autumn palette'), [{ name: 'Leaves' }]);
    const fake = fakeContent({ collections: [autumn] });
    renderApp(`/collections/${autumn.id}`);
    await screen.findByRole('heading', { name: 'Autumn palette' });

    const events = await choose([png('peaks.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    expect(await within(popup).findByLabelText('Section in Autumn palette')).toHaveValue('');
    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    await waitFor(() => {
      expect(uploads(fake)).toHaveLength(1);
    });
    expect(uploads(fake)[0]?.query.get('sectionId')).toBeNull();
  });

  it('CORE-HID-5: the popup offers a hidden collection in its place with "Hidden"; saving into it says it stays out of the library', async () => {
    signedIn();
    const memes = hidden(collection(1, 'Memes'));
    fakeContent({ collections: [collection(2, 'Night skies'), memes] });
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = await choose([png('cat.png')]);
    const popup = await screen.findByRole('dialog', { name: 'Save 1 image' });
    const rows = () =>
      within(within(popup).getByRole('group', { name: 'Collection' }))
        .getAllByRole('radio')
        .map((radio) => radio.closest('label')?.textContent);
    await waitFor(() => {
      expect(rows()).toEqual(['Unsorted', 'Night skies', 'MemesHidden']);
    });
    await events.click(within(popup).getByRole('radio', { name: /Memes/ }));
    await events.click(within(popup).getByRole('button', { name: 'Save' }));

    const panel = await screen.findByRole('region', { name: 'Uploads' });
    expect(await within(panel).findByText('Saved to Memes, hidden from the library')).toBeInTheDocument();
    expect(within(panel).getByRole('link', { name: 'Open Memes' })).toHaveAttribute('href', `/collections/${memes.id}`);
    // The library does not show it.
    expect(await screen.findByRole('heading', { name: 'Your library is empty' })).toBeInTheDocument();
  });

  it('CORE-HID-5: a duplicate that is hidden links to the image inside its hidden collection', async () => {
    signedIn();
    const memes = hidden(collection(1, 'Memes'));
    const fake = fakeContent({ collections: [memes] });
    renderApp(`/collections/${memes.id}`);
    await screen.findByRole('heading', { name: /Memes/ });
    let events = await choose([png('cat.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));
    const panel = await screen.findByRole('region', { name: 'Uploads' });
    await within(panel).findByRole('heading', { name: '1 image saved' });
    const cat = fake.images[0];

    events = await choose([png('cat again.png', 'cat.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));

    expect(await within(panel).findByRole('link', { name: 'Open cat again.png' })).toHaveAttribute(
      'href',
      `/items/${cat?.id ?? ''}?in=collection&collectionId=${memes.id}`,
    );
  });
});
