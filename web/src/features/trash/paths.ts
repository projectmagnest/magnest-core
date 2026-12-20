export const TRASH_PATH = '/trash';
export const TRASH_ITEM_PATH = '/trash/items/:itemId';

export type TrashTab = 'images' | 'collections';

/** The trash page on a tab; images are the default. */
export const trashPath = (tab: TrashTab = 'images') => (tab === 'images' ? TRASH_PATH : `${TRASH_PATH}?tab=${tab}`);

export const trashItemPath = (itemId: string) => `${TRASH_PATH}/items/${itemId}`;
