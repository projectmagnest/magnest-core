import { createContext } from 'react';

/**
 * Where new images go: a collection, or Unsorted when `collectionId` is left out (CORE-IMG-2), and a section of that
 * collection (CORE-SEC-9).
 */
export interface SaveTarget {
  collectionId?: string;
  sectionId?: string;
}

/**
 * Adding images, provided by the saving-images feature in the app shell. The library only declares it, so pages can
 * show "Add images" without importing that feature (it builds on the library).
 */
export interface AddImages {
  /** Opens the device's file chooser; the chosen files go to the save popup with [target] selected. */
  choose: (target: SaveTarget) => void;
  /** Why images cannot be added right now (CORE-IMG-12); the buttons are turned off with this as their tooltip. */
  unavailable?: string | undefined;
}

export const AddImagesContext = createContext<AddImages | null>(null);
