/**
 * A URL for showing [file] in an `img`; empty where the browser makes none, which shows the file's name and size
 * instead. Revoke it with [revoke].
 */
export function objectUrl(file: Blob): string {
  try {
    return URL.createObjectURL(file);
  } catch {
    return '';
  }
}

export function revoke(url: string) {
  if (url) URL.revokeObjectURL(url);
}
