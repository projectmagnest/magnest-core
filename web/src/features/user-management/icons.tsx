function Svg({ size, children }: { size: number; children: React.ReactNode }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.75"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {children}
    </svg>
  );
}

/** A chain link: an invitation or reset link was made. */
export function LinkIcon({ size = 22 }: { size?: number }) {
  return (
    <Svg size={size}>
      <path d="M10 13a5 5 0 0 0 7.5.5l3-3a5 5 0 0 0-7-7l-1.7 1.7" />
      <path d="M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7" />
    </Svg>
  );
}

/** A broken link: an invitation that no longer works. */
export function LinkOffIcon({ size = 48 }: { size?: number }) {
  return (
    <Svg size={size}>
      <path d="M10 13a5 5 0 0 0 7.5.5l1.2-1.2M14 11a5 5 0 0 0-7.5-.5l-3 3a5 5 0 0 0 7 7l1.7-1.7" />
      <path d="M16.5 6.5l1-1a2.5 2.5 0 0 1 3.5 3.5l-1 1M3 3l18 18" />
    </Svg>
  );
}

/** A shield: something protects the server, e.g. the last admin. */
export function ShieldIcon({ size = 22 }: { size?: number }) {
  return (
    <Svg size={size}>
      <path d="M12 3l8 3v6c0 4.5-3.4 8-8 9-4.6-1-8-4.5-8-9V6z" />
      <path d="M12 8v4M12 15h.01" />
    </Svg>
  );
}

/** A magnifier, inside search fields. */
export function SearchIcon() {
  return (
    <Svg size={16}>
      <circle cx="11" cy="11" r="7" />
      <path d="M20 20l-4-4" />
    </Svg>
  );
}

/** A bin: delete an account. */
export function TrashIcon({ size = 22 }: { size?: number }) {
  return (
    <Svg size={size}>
      <path d="M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13" />
    </Svg>
  );
}

/** A phone with a key: the second factor. */
export function KeyIcon({ size = 22 }: { size?: number }) {
  return (
    <Svg size={size}>
      <circle cx="8" cy="15" r="4" />
      <path d="M10.8 12.2 20 3M17 6l3 3M14 9l2 2" />
    </Svg>
  );
}
