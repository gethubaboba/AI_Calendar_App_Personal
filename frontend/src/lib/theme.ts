export type ThemeMode = 'light' | 'dark' | 'system';
export function applyTheme(mode: ThemeMode) {
  if (typeof document === 'undefined') return;
  localStorage.setItem('calendar_theme', mode);
  document.documentElement.dataset.theme = mode === 'system'
    ? (matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light') : mode;
}
