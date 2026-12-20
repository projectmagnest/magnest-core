import { useTranslation } from 'react-i18next';

/** "19 December 2026" in the locale the texts name (`dateLocale`). */
export function useFormatDate() {
  const { t } = useTranslation();
  const format = new Intl.DateTimeFormat(t('dateLocale'), { day: 'numeric', month: 'long', year: 'numeric' });
  return (iso: string) => format.format(new Date(iso));
}

const UNITS: [Intl.RelativeTimeFormatUnit, number][] = [
  ['minute', 60],
  ['hour', 60 * 60],
  ['day', 24 * 60 * 60],
  ['week', 7 * 24 * 60 * 60],
  ['month', 30 * 24 * 60 * 60],
  ['year', 365 * 24 * 60 * 60],
];

/**
 * "3 weeks ago", "yesterday", or `null` for the last two minutes ("Active now"): use is recorded at most once a
 * minute.
 */
export function useFormatLastUse() {
  const { t } = useTranslation();
  const format = new Intl.RelativeTimeFormat(t('dateLocale'), { numeric: 'auto' });
  return (iso: string, now: number = Date.now()): string | null => {
    const seconds = Math.max(0, (now - new Date(iso).getTime()) / 1000);
    if (seconds < 120) return null;
    let unit = UNITS[0];
    for (const candidate of UNITS) if (seconds >= candidate[1]) unit = candidate;
    const [name, length] = unit ?? ['minute', 60];
    return format.format(-Math.floor(seconds / length), name);
  };
}

/** "19 Dec 2026", for dates in tables. */
export function useFormatShortDate() {
  const { t } = useTranslation();
  const format = new Intl.DateTimeFormat(t('dateLocale'), { day: 'numeric', month: 'short', year: 'numeric' });
  return (iso: string) => format.format(new Date(iso));
}

/** "15:06": the time of day in the user's own time zone, for expiry times. */
export function useFormatTime() {
  const { t } = useTranslation();
  const format = new Intl.DateTimeFormat(t('dateLocale'), { hour: '2-digit', minute: '2-digit' });
  return (iso: string) => format.format(new Date(iso));
}

/** "in 7 days", "tomorrow", "in 5 hours": how long until [iso], for expiry dates. */
export function useFormatTimeLeft() {
  const { t } = useTranslation();
  const format = new Intl.RelativeTimeFormat(t('dateLocale'), { numeric: 'auto' });
  return (iso: string, now: number = Date.now()): string => {
    const seconds = Math.max(0, (new Date(iso).getTime() - now) / 1000);
    const hours = seconds / 3600;
    if (hours < 1) return format.format(Math.max(1, Math.ceil(seconds / 60)), 'minute');
    if (hours < 24) return format.format(Math.floor(hours), 'hour');
    return format.format(Math.floor(hours / 24), 'day');
  };
}

const BYTE_UNITS = ['byte', 'kilobyte', 'megabyte', 'gigabyte', 'terabyte', 'petabyte'] as const;

/** "12.4 GB", "820 MB", "0 B": decimal units (1 GB = 1000 MB), as storage is sold; three significant digits. */
export function useFormatBytes() {
  const { t } = useTranslation();
  const locale = t('dateLocale');
  return (bytes: number): string => {
    let value = Math.max(0, bytes);
    let unit = 0;
    while (value >= 1000 && unit < BYTE_UNITS.length - 1) {
      value /= 1000;
      unit++;
    }
    // Intl's short name for a plain byte is "byte"; storage lists write "B".
    if (unit === 0) return `${new Intl.NumberFormat(locale).format(value)} B`;
    return new Intl.NumberFormat(locale, {
      style: 'unit',
      unit: BYTE_UNITS[unit],
      unitDisplay: 'short',
      maximumSignificantDigits: 3,
    }).format(value);
  };
}
