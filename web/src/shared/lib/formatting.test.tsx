import { renderHook } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import '@/i18n';
import { useFormatBytes } from './formatting';

describe('useFormatBytes', () => {
  it('CORE-USER-4: decimal units with three significant digits', () => {
    const { result } = renderHook(() => useFormatBytes());
    const format = result.current;

    expect(format(0)).toBe('0 B');
    expect(format(999)).toBe('999 B');
    expect(format(820_000_000)).toBe('820 MB');
    expect(format(12_400_000_000)).toBe('12.4 GB');
    expect(format(1_000_000_000_000_000_000)).toBe('1,000 PB');
  });
});
