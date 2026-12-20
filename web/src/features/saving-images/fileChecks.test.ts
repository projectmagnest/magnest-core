import { describe, expect, it } from 'vitest';
import { check, sniff } from './fileChecks';

const bytes = (...parts: (string | number[])[]): Uint8Array<ArrayBuffer> =>
  new Uint8Array(
    parts.flatMap((part) => (typeof part === 'string' ? Array.from(part, (char) => char.charCodeAt(0)) : part)),
  );

/** An ISO-BMFF `ftyp` box with a major brand and compatible brands (AVIF and HEIC files start with one). */
const ftyp = (major: string, ...compatible: string[]) => {
  const size = 16 + compatible.length * 4;
  return bytes([0, 0, 0, size], 'ftyp', major, [0, 0, 0, 0], ...compatible);
};

const file = (content: Uint8Array<ArrayBuffer> | string, name: string, type = '') =>
  new File([content], name, { type });

describe('sniff', () => {
  it('CORE-IMG-4: tells the supported formats by their first bytes', () => {
    expect(sniff(bytes([0xff, 0xd8, 0xff, 0xe0]))).toBe('jpeg');
    expect(sniff(bytes([0x89], 'PNG\r\n', [0x1a], '\n'))).toBe('png');
    expect(sniff(bytes('GIF89a'))).toBe('gif');
    expect(sniff(bytes('RIFF', [1, 2, 3, 4], 'WEBPVP8 '))).toBe('webp');
    expect(sniff(ftyp('avif', 'mif1', 'miaf'))).toBe('avif');
    // A generic HEIF major brand with AVIF among the compatible ones is AVIF.
    expect(sniff(ftyp('mif1', 'avif'))).toBe('avif');
  });

  it('CORE-IMG-5: tells HEIC and SVG apart from unknown files', () => {
    expect(sniff(ftyp('heic', 'mif1'))).toBe('heic');
    expect(sniff(bytes('<?xml version="1.0"?><svg xmlns="http://www.w3.org/2000/svg">'))).toBe('svg');
    expect(sniff(bytes('  <svg viewBox="0 0 1 1">'))).toBe('svg');
    expect(sniff(bytes('%PDF-1.7'))).toBeUndefined();
  });
});

describe('check', () => {
  it('CORE-IMG-5: judges a renamed file by its content', async () => {
    expect(await check(file(bytes('GIF89a'), 'photo.jpg'), undefined)).toBeUndefined();
    expect(await check(file('just text', 'photo.png', 'image/png'), undefined)).toEqual({ kind: 'unsupported' });
  });

  it('CORE-IMG-5: names SVG and HEIC by name or type too, so the reason is right even without a known header', async () => {
    expect(await check(file('anything', 'logo.svg'), undefined)).toEqual({ kind: 'svg' });
    expect(await check(file('anything', 'IMG_2041.HEIC'), undefined)).toEqual({ kind: 'heic' });
    expect(await check(file('anything', 'photo', 'image/heif'), undefined)).toEqual({ kind: 'heic' });
  });

  it('CORE-IMG-4: refuses a file above the size limit, measured before compression', async () => {
    const png = file(bytes([0x89], 'PNG\r\n', [0x1a], '\n', 'x'.repeat(100)), 'panorama.png');
    expect(await check(png, 100)).toEqual({ kind: 'tooLarge', limit: 100 });
    expect(await check(png, png.size)).toBeUndefined();
    // Without the limit (not loaded), the server decides.
    expect(await check(png, undefined)).toBeUndefined();
  });
});
