import { useTranslation } from 'react-i18next';
import { RadioCards } from '@/shared/ui';
import { MAX_SIDES, QUALITIES } from './api';

const QUALITY_HINTS = {
  90: 'imageSettings.quality90',
  95: 'imageSettings.quality95',
  100: 'imageSettings.quality100',
} as const;

interface CompressionChoicesProps {
  /** Form names, unique on the page. */
  name: string;
  maxSide: number;
  quality: number;
  onChange: (maxSide: number, quality: number) => void;
}

/** Longest side and quality of compressed images, the same on Settings › Images and Admin › Images (CORE-IMG-14, 15). */
export function CompressionChoices({ name, maxSide, quality, onChange }: CompressionChoicesProps) {
  const { t } = useTranslation();
  return (
    <>
      <RadioCards
        legend={t('imageSettings.maxSide')}
        name={`${name}-side`}
        inline
        value={maxSide}
        options={MAX_SIDES.map((side) => ({ value: side, label: t('imageSettings.side', { side }) }))}
        footnote={t('imageSettings.sideHint')}
        onChange={(side) => {
          onChange(side, quality);
        }}
      />
      <RadioCards
        legend={t('imageSettings.quality')}
        name={`${name}-quality`}
        value={quality}
        options={QUALITIES.map((one) => ({
          value: one,
          label: t('imageSettings.percent', { quality: one }),
          hint: t(QUALITY_HINTS[one]),
        }))}
        onChange={(one) => {
          onChange(maxSide, one);
        }}
      />
    </>
  );
}
