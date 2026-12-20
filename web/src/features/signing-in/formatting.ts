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
