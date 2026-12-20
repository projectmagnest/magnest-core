import { createContext, use, useMemo } from 'react';

export interface ToastMessage {
  text: string;
  /** One action, such as "Undo". Choosing it closes the message. */
  action?: { label: string; onAction: () => void };
}

export const ToastContext = createContext<((message: ToastMessage) => void) | null>(null);

/** Shows a short message at the bottom of the screen (see `ToastProvider`); nothing outside the app shell. */
export function useToast() {
  const show = use(ToastContext);
  return useMemo(() => show ?? (() => undefined), [show]);
}
