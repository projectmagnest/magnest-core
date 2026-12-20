const DAY_MS = 24 * 60 * 60 * 1000;

/** From the last three days on, the days left are highlighted (CORE-TRASH-2). */
export const SOON_DAYS = 3;

/**
 * Whole days until [purgeAt], rounded up: just moved with 30 days kept is "30 days left", the last day is "1 day
 * left". Never less than 1 while it is still shown (the server deletes within the hour after the date).
 */
export function daysLeft(purgeAt: string, now: number = Date.now()): number {
  return Math.max(1, Math.ceil((new Date(purgeAt).getTime() - now) / DAY_MS));
}
