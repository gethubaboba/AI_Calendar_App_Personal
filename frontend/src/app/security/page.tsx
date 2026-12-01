'use client';
import { useEffect } from 'react';
import { useRouter } from 'next/navigation';
export default function SecurityPage(){const router=useRouter();useEffect(()=>router.replace('/account'),[router]);return <p>Открываем настройки аккаунта…</p>;}
