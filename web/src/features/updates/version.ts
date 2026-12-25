/** What kind of build a server version names (PRD architecture/releases.md): a release, an alpha or a local build. */
export type VersionKind = 'stable' | 'alpha' | 'dev';

export function versionKind(version: string): VersionKind {
  if (/^\d+\.\d+\.\d+-alpha\.\d+$/.test(version)) return 'alpha';
  if (/^\d+\.\d+\.\d+$/.test(version)) return 'stable';
  return 'dev';
}

/** The public list of Magnest releases, with notes, compose.yaml and default.env.example. */
export const RELEASES_URL = 'https://github.com/projectmagnest/magnest-core/releases';
