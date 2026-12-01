'use client';
import { useEffect } from 'react';
import { applyTheme, type ThemeMode } from '@/lib/theme';
export { applyTheme } from '@/lib/theme';
export default function ThemeProvider() {
  useEffect(() => {
    const update = () => applyTheme((localStorage.getItem('calendar_theme') || 'system') as ThemeMode);
    const media = matchMedia('(prefers-color-scheme: dark)');
    media.addEventListener('change', update); update();
    return () => media.removeEventListener('change', update);
  }, []);
  return null;
}
