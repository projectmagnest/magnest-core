import { useCallback, useEffect, useState, type ReactNode } from 'react';
import { ToastContext, type ToastMessage } from './useToast';
import styles from './Toast.module.css';

const SHOWN_MS = 8000;

/**
 * Short messages at the bottom of the screen (UI kit toast, PRD library-moved-to-trash.html), one at a time: a new
 * one replaces the old. Each stays 8 seconds, longer while pointed at or focused. Mounted by the app shell, so a
 * message stays when its page changes (the next image after moving one to the trash).
 */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [message, setMessage] = useState<(ToastMessage & { key: number }) | null>(null);
  const [held, setHeld] = useState(false);
  const show = useCallback((next: ToastMessage) => {
    setMessage({ ...next, key: Date.now() });
  }, []);

  useEffect(() => {
    if (!message || held) return undefined;
    const timer = setTimeout(() => {
      setMessage(null);
    }, SHOWN_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [message, held]);

  return (
    <ToastContext value={show}>
      {children}
      <div className={styles['region']} role="status" aria-live="polite">
        {message && (
          <div
            key={message.key}
            className={styles['toast']}
            onPointerEnter={() => {
              setHeld(true);
            }}
            onPointerLeave={() => {
              setHeld(false);
            }}
            onFocus={() => {
              setHeld(true);
            }}
            onBlur={() => {
              setHeld(false);
            }}
          >
            <span>{message.text}</span>
            {message.action && (
              <button
                type="button"
                className={styles['action']}
                onClick={() => {
                  message.action?.onAction();
                  setMessage(null);
                  setHeld(false);
                }}
              >
                {message.action.label}
              </button>
            )}
          </div>
        )}
      </div>
    </ToastContext>
  );
}
