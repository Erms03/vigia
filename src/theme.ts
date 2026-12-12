/** Paleta y medidas de toda la app. Oscura, sobria, con color solo donde significa algo. */
export const colors = {
  bg: '#07090D',
  surface: '#0F131A',
  surfaceHi: '#161B24',
  border: 'rgba(255,255,255,0.07)',
  text: '#F2F4F8',
  muted: '#8A93A6',
  faint: '#5B6475',

  safe: '#2EE59D',
  danger: '#FF4757',
  warn: '#FFB020',
  idle: '#7C8CFF',
};

export const radius = { sm: 12, md: 18, lg: 26, pill: 999 };

export const space = { xs: 6, sm: 10, md: 16, lg: 24, xl: 32 };

export const type = {
  hero: { fontSize: 30, fontWeight: '800' as const, letterSpacing: -0.5 },
  title: { fontSize: 17, fontWeight: '700' as const },
  body: { fontSize: 15, fontWeight: '500' as const },
  small: { fontSize: 13, lineHeight: 19 },
  label: { fontSize: 11, fontWeight: '700' as const, letterSpacing: 1.4, textTransform: 'uppercase' as const },
};

/** Color con transparencia a partir de un hex #RRGGBB. */
export function alpha(hex: string, a: number) {
  const n = parseInt(hex.slice(1), 16);
  return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${a})`;
}
