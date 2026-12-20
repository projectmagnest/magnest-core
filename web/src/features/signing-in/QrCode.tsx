import { useMemo } from 'react';
import { create } from 'qrcode';
import styles from './SecuritySettings.module.css';

/**
 * [value] as a QR code (npm `qrcode`), drawn as one SVG path: dark squares on white with a two-module quiet zone, as
 * in the PRD mockup. Authenticator apps read it from the screen.
 */
export function QrCode({ value, label }: { value: string; label: string }) {
  const { size, path } = useMemo(() => {
    const modules = create(value, { errorCorrectionLevel: 'M' }).modules;
    let d = '';
    for (let row = 0; row < modules.size; row++) {
      for (let column = 0; column < modules.size; column++) {
        if (modules.get(row, column)) d += `M${String(column)} ${String(row)}h1v1h-1z`;
      }
    }
    return { size: modules.size, path: d };
  }, [value]);

  return (
    <svg
      role="img"
      aria-label={label}
      className={styles['qr']}
      width="168"
      height="168"
      viewBox={`-2 -2 ${String(size + 4)} ${String(size + 4)}`}
      shapeRendering="crispEdges"
    >
      <path d={path} className={styles['qrModules']} />
    </svg>
  );
}
