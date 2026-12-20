import { objectUrl } from './objectUrl';

// Checks in the browser before anything is uploaded (CORE-IMG-4, 5). The server checks every file again; these only
// let the popup name files that cannot be saved, with the reason, before the user presses "Save".

export type Rejection =
  { kind: 'svg' } | { kind: 'heic' } | { kind: 'unsupported' } | { kind: 'tooLarge'; limit: number };

export interface CheckedFile {
  /** Unique in the popup, also for two files of the same name. */
  id: string;
  file: File;
  /** An object URL for the thumbnail (empty where the browser makes none); whoever ends with the file revokes it. */
  previewUrl: string;
  rejection?: Rejection;
}

type Format = 'jpeg' | 'png' | 'gif' | 'webp' | 'avif' | 'heic' | 'svg';

const HEAD_BYTES = 64;
const AVIF_BRANDS = new Set(['avif', 'avis']);
const HEIC_BRANDS = new Set(['heic', 'heix', 'hevc', 'hevx', 'heim', 'heis', 'hevm', 'hevs', 'mif1', 'msf1']);

function ascii(bytes: Uint8Array, start: number, length: number) {
  return String.fromCharCode(...bytes.subarray(start, start + length));
}

/** The format by the first bytes of a file, as the server decides it; `undefined` for anything else. */
export function sniff(bytes: Uint8Array): Format | undefined {
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return 'jpeg';
  if (ascii(bytes, 0, 8) === '\x89PNG\r\n\x1a\n') return 'png';
  if (ascii(bytes, 0, 4) === 'GIF8') return 'gif';
  if (ascii(bytes, 0, 4) === 'RIFF' && ascii(bytes, 8, 4) === 'WEBP') return 'webp';
  if (ascii(bytes, 4, 4) === 'ftyp') {
    // The major brand, then the compatible brands up to the end of the box: AVIF wins over the generic HEIF brands.
    const boxSize = Math.min(
      bytes.length,
      (bytes[0] ?? 0) * 2 ** 24 + ((bytes[1] ?? 0) << 16) + ((bytes[2] ?? 0) << 8) + (bytes[3] ?? 0),
    );
    const brands = [ascii(bytes, 8, 4)];
    for (let offset = 16; offset + 4 <= boxSize; offset += 4) brands.push(ascii(bytes, offset, 4));
    if (brands.some((brand) => AVIF_BRANDS.has(brand))) return 'avif';
    if (brands.some((brand) => HEIC_BRANDS.has(brand))) return 'heic';
    return undefined;
  }
  const text = ascii(bytes, 0, bytes.length).trimStart().toLowerCase();
  if (text.startsWith('<svg') || (text.startsWith('<?xml') && text.includes('<svg'))) return 'svg';
  return undefined;
}

async function head(file: File): Promise<Uint8Array> {
  return new Uint8Array(await file.slice(0, HEAD_BYTES).arrayBuffer());
}

/**
 * Why [file] cannot be saved, or `undefined` when it may be: the format by content (a renamed file is judged by what
 * it is), SVG (scripts) and HEIC (with what to do) by name and type too, and the size against [maxFileSize] when the
 * limit is known.
 */
export async function check(file: File, maxFileSize: number | undefined): Promise<Rejection | undefined> {
  const name = file.name.toLowerCase();
  const format = sniff(await head(file));
  if (format === 'svg' || file.type === 'image/svg+xml' || name.endsWith('.svg')) return { kind: 'svg' };
  if (format === 'heic' || /\.(heic|heif)$/.test(name) || /^image\/hei[cf]/.test(file.type)) return { kind: 'heic' };
  if (format === undefined) return { kind: 'unsupported' };
  if (maxFileSize !== undefined && file.size > maxFileSize) return { kind: 'tooLarge', limit: maxFileSize };
  return undefined;
}

let nextId = 0;

/** Checks every file; the order stays as chosen. */
export async function checkAll(files: readonly File[], maxFileSize: number | undefined): Promise<CheckedFile[]> {
  return Promise.all(
    files.map(async (file) => {
      nextId++;
      const rejection = await check(file, maxFileSize);
      return {
        id: `file-${String(nextId)}`,
        file,
        previewUrl: objectUrl(file),
        ...(rejection ? { rejection } : {}),
      };
    }),
  );
}
