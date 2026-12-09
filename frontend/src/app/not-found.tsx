import Link from 'next/link';
import type { Metadata } from 'next';

export const metadata: Metadata = { title: 'Страница не найдена — Умный Календарь' };

export default function NotFound() {
  return (
    <main className="min-h-screen flex flex-col items-center justify-center gap-4 p-6 text-center">
      <h1 className="font-bold text-slate-800">Страница не найдена</h1>
      <p className="text-slate-600">Проверьте адрес или вернитесь к календарю.</p>
      <Link href="/dashboard" className="rounded-xl bg-emerald-500 px-4 py-3 text-white">Открыть календарь</Link>
    </main>
  );
}
