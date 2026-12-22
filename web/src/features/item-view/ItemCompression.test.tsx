import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { fakeContent, image } from '@/test/content';
import { signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';

const photo = image(1);
const moving = image(2, { format: 'gif', animated: true, animatedPreview: true });
const packed = image(3, { format: 'webp', width: 758, height: 1024 });
const item = (id: string) => `/items/${id}?in=library`;

/** The value next to a label in the details. */
function fact(label: string) {
  const term = screen.getByText(label, { selector: 'dt' });
  return term.nextElementSibling?.textContent;
}

describe('compressing in the item view', () => {
  it('CORE-COMP-1: an original says "Original"; a compressed image names its settings and what it was before', async () => {
    signedIn();
    fakeContent({ images: [packed, photo], compressed: [packed.id] });
    renderApp(item(packed.id));

    await screen.findByText('Stored as');
    expect(fact('Stored as')).toBe('Compressed: 1024 px, 95%');
    expect(fact('Before compressing')).toBe('2400 × 3240 px, 3.2 MB');
    expect(fact('File size')).toBe('298 kB');
    expect(screen.queryByText(/Compress to save space/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'More actions for this image' })).not.toBeInTheDocument();
  });

  it('CORE-COMP-2: a large original suggests compressing until "Keep original" hides it for good', async () => {
    signedIn();
    const fake = fakeContent({ images: [photo] });
    const events = userEvent.setup();
    renderApp(item(photo.id));

    expect(await screen.findByText('Original, 3.2 MB. Compress to save space.')).toBeInTheDocument();
    expect(fact('Stored as')).toBe('Original');
    await events.click(screen.getByRole('button', { name: 'Keep original' }));

    await waitFor(() => {
      expect(screen.queryByText(/Compress to save space/)).not.toBeInTheDocument();
    });
    expect(fake.requests.some((one) => one.method === 'PUT' && one.path.endsWith('/keep-original'))).toBe(true);
    // "Compress" is still in the "…" menu.
    await events.click(screen.getByRole('button', { name: 'More actions for this image' }));
    expect(screen.getByRole('menuitem', { name: 'Compress' })).toBeInTheDocument();
  });

  it('CORE-COMP-2, CORE-COMP-3: animated images get neither the suggestion nor "Compress"', async () => {
    signedIn();
    fakeContent({ images: [moving] });
    renderApp(item(moving.id));

    await screen.findByText('Stored as');
    expect(screen.queryByText(/Compress to save space/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'More actions for this image' })).not.toBeInTheDocument();
  });

  it('CORE-COMP-3: "Compress" asks first with the size, quality and space freed, then changes only the file', async () => {
    signedIn();
    const fake = fakeContent({ images: [photo], compression: { maxSide: 1080, quality: 90 } });
    const events = userEvent.setup();
    renderApp(item(photo.id));

    await events.click(await screen.findByRole('button', { name: 'More actions for this image' }));
    await events.click(screen.getByRole('menuitem', { name: 'Compress' }));
    const dialog = await screen.findByRole('dialog', { name: 'Compress this image?' });
    expect(dialog).toHaveTextContent(
      'It is converted to WebP with your settings: up to 1080 px on the longest side, 90% quality. This frees about 2.9 MB.',
    );
    expect(dialog).toHaveTextContent('The original is deleted for good.');
    await events.click(within(dialog).getByRole('button', { name: 'Compress' }));

    expect(await screen.findByText('Compressed. 2.9 MB freed.')).toBeInTheDocument();
    expect(screen.queryByRole('dialog', { name: 'Compress this image?' })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(fact('Stored as')).toBe('Compressed: 1080 px, 90%');
    });
    expect(fake.compressedNow(photo.id)).toBe(true);
    expect(screen.getByLabelText('Title')).toHaveValue('Image 1');
  });

  it('CORE-COMP-3: "Cancel" changes nothing', async () => {
    signedIn();
    const fake = fakeContent({ images: [photo] });
    const events = userEvent.setup();
    renderApp(item(photo.id));

    await events.click(await screen.findByRole('button', { name: 'Compress' }));
    const dialog = await screen.findByRole('dialog', { name: 'Compress this image?' });
    await events.click(within(dialog).getByRole('button', { name: 'Cancel' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fake.compressedNow(photo.id)).toBe(false);
  });
});

describe('compressing several images', () => {
  it('CORE-COMP-4: the bar compresses the originals of the selection in the background and sums it up at the end', async () => {
    signedIn();
    const fake = fakeContent({ images: [packed, moving, photo], compressed: [packed.id] });
    const events = userEvent.setup();
    renderApp('/');

    for (const name of ['Image 1', 'Image 2', 'Image 3']) {
      await events.click(await screen.findByRole('checkbox', { name: `Select ${name}` }));
    }
    await events.click(
      within(screen.getByRole('region', { name: 'Selected images' })).getByRole('button', { name: 'Compress' }),
    );

    const dialog = await screen.findByRole('dialog', { name: 'Compress 1 image?' });
    expect(dialog).toHaveTextContent('1 of the 3 selected images is an original.');
    expect(dialog).toHaveTextContent('up to 1024 px on the longest side, 95% quality.');
    expect(dialog).toHaveTextContent('The other 2 are already compressed or animated and are skipped.');
    expect(dialog).toHaveTextContent('The original is deleted for good.');
    await events.click(within(dialog).getByRole('button', { name: 'Compress' }));

    expect(await screen.findByText('Compressing 1 image in the background.')).toBeInTheDocument();
    expect(
      await screen.findByText('1 compressed, 2 skipped, 2.9 MB freed.', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(fake.compressedNow(photo.id)).toBe(true);
    await waitFor(() => {
      expect(fake.runs).toHaveLength(0);
    });
  });

  it('CORE-COMP-4: a summary not seen yet is shown on the next visit', async () => {
    signedIn();
    const fake = fakeContent({ images: [photo] });
    fake.runs.push({
      id: '00000000-0000-0000-0003-000000000009',
      state: 'finished',
      total: 24,
      compressed: 18,
      skipped: 5,
      failed: 1,
      freedBytes: 74_000_000,
      startedAt: '2026-12-22T10:00:00Z',
      finishedAt: '2026-12-22T10:05:00Z',
      asked: 0,
      itemIds: [],
    });
    renderApp('/');

    expect(await screen.findByText('18 compressed, 5 skipped, 1 failed, 74 MB freed.')).toBeInTheDocument();
    await waitFor(() => {
      expect(fake.runs).toHaveLength(0);
    });
  });
});
