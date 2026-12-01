'use client';
import { useEffect, useState } from 'react';
import { useRouter } from 'next/navigation';
import Header from '@/components/Header';
import SecuritySettings from '@/components/SecuritySettings';
import { applyTheme } from '@/components/ThemeProvider';
import { apiGetMe, apiUpdateAccount, apiAvatar, apiChangePassword, apiRequestEmail, apiConfirmEmail, tokens, type UserProfile } from '@/lib/api';

export default function AccountPage() {
  const router = useRouter();
  const [profile, setProfile] = useState<UserProfile | null>(null);
  const [name, setName] = useState(''); const [username, setUsername] = useState('');
  const [email, setEmail] = useState(''); const [emailCode, setEmailCode] = useState('');
  const [password, setPassword] = useState(''); const [factor, setFactor] = useState('');
  const [newPassword, setNewPassword] = useState(''); const [confirmation, setConfirmation] = useState('');
  const [busy, setBusy] = useState(false); const [error, setError] = useState(''); const [message, setMessage] = useState('');
  const load = async () => {
    const user = await apiGetMe(); setProfile(user); setName(user.name); setUsername(user.username);
    setEmail(user.email || ''); applyTheme(user.theme || 'system');
  };
  useEffect(() => {
    if (!tokens.hasSession()) { router.replace('/auth'); return; }
    load().catch(e => setError(e.message));
  }, []);
  const run = async (action: () => Promise<void>) => {
    if (busy) return; setBusy(true); setError(''); setMessage('');
    try { await action(); setPassword(''); setFactor(''); }
    catch(e) { setError(e instanceof Error ? e.message : 'Не удалось сохранить'); }
    finally { setBusy(false); }
  };
  const saveSettings = (data: Partial<UserProfile>) => run(async () => {
    const updated = await apiUpdateAccount(data); setProfile(updated); applyTheme(updated.theme); setMessage('Настройки сохранены');
  });
  const field = 'block w-full mt-1 px-3 py-3 border border-slate-200 rounded-xl bg-white';
  const button = 'px-4 py-3 rounded-xl bg-emerald-600 text-white disabled:opacity-50';
  const panel = 'bg-white border border-slate-100 rounded-2xl p-5 space-y-4';
  const avatar = async (file: File) => {
    if(file.size > 10 * 1024 * 1024) throw Error('Выберите изображение до 10 МиБ');
    const bitmap = await createImageBitmap(file); const canvas = document.createElement('canvas');
    const scale = Math.min(1, 256 / Math.max(bitmap.width, bitmap.height));
    canvas.width = Math.round(bitmap.width * scale); canvas.height = Math.round(bitmap.height * scale);
    const ctx = canvas.getContext('2d'); if(!ctx) {bitmap.close();throw Error('Не удалось обработать изображение');}
    ctx.fillStyle = 'white'; ctx.fillRect(0,0,canvas.width,canvas.height); ctx.drawImage(bitmap,0,0,canvas.width,canvas.height); bitmap.close();
    const blob = await new Promise<Blob>((resolve,reject) => canvas.toBlob(b => b ? resolve(b) : reject(Error('Не удалось обработать фото')), 'image/jpeg', 0.85));
    setProfile(await apiAvatar(new File([blob], 'avatar.jpg', {type:'image/jpeg'})));
  };
  return <div className="min-h-screen bg-slate-50">
    <Header userName={profile?.name || ''} onCreateEvent={() => router.push('/dashboard')} onLogout={() => {tokens.clear();router.push('/auth');}} />
    <main className="max-w-2xl mx-auto p-4 sm:p-6 pb-24 space-y-5">
      <div><h1 className="text-3xl font-semibold text-slate-800">Аккаунт</h1><p className="text-slate-500 mt-1">Профиль, настройки и безопасность</p></div>
      {error && <p role="alert" className="bg-red-50 text-red-700 p-3 rounded-xl">{error}</p>}
      {message && <p role="status" className="bg-emerald-50 text-emerald-800 p-3 rounded-xl">{message}</p>}
      {!profile ? <button className={button} onClick={() => run(load)}>Загрузить аккаунт</button> : <>
        <section className={panel}>
          <h2 className="text-xl font-semibold">Профиль</h2>
          <div className="flex items-center gap-4">
            {profile.avatar_url ? <img src={profile.avatar_url} alt="Ваш аватар" className="w-20 h-20 rounded-full object-cover"/> : <div className="w-20 h-20 rounded-full bg-emerald-100 flex items-center justify-center text-2xl text-emerald-700">{profile.name.slice(0,1).toUpperCase()}</div>}
            <label className="text-emerald-700 cursor-pointer">Изменить фото<input aria-label="Изменить аватар" className="block text-xs mt-2 max-w-full" type="file" accept="image/png,image/jpeg,image/webp" disabled={busy} onChange={e => {const file=e.target.files?.[0];if(file)run(()=>avatar(file));e.target.value='';}}/></label>
          </div>
          {profile.avatar_url && <button disabled={busy} className="text-sm text-slate-500" onClick={() => run(async()=>setProfile(await apiAvatar()))}>Удалить аватар</button>}
          <label className="block text-sm">Отображаемое имя<input aria-label="Отображаемое имя" className={field} value={name} onChange={e=>setName(e.target.value)} maxLength={255}/></label>
          <label className="block text-sm">Логин<input aria-label="Логин аккаунта" className={field} value={username} onChange={e=>setUsername(e.target.value)} maxLength={64}/></label>
          <p className="text-xs text-slate-500">Логин уникален и используется для входа. Для его изменения подтвердите пароль ниже.</p>
          <button className={button} disabled={busy} onClick={()=>run(async()=>{setProfile(await apiUpdateAccount({name,username,...(username!==profile.username?{password,code:factor}:{})}));setMessage('Профиль сохранён');})}>Сохранить профиль</button>
        </section>
        <section className={panel}>
          <h2 className="text-xl font-semibold">Настройки</h2>
          <label className="block text-sm">Тема<select aria-label="Тема оформления" className={field} value={profile.theme} disabled={busy} onChange={e=>saveSettings({theme:e.target.value as UserProfile['theme']})}><option value="system">Как на устройстве</option><option value="light">Светлая</option><option value="dark">Тёмная</option></select></label>
          <label className="flex gap-3 items-center"><input type="checkbox" checked={profile.reminders_enabled} disabled={busy} onChange={e=>saveSettings({reminders_enabled:e.target.checked})}/>Напоминания на Android</label>
          <p className="text-xs text-slate-500">Разрешите уведомления в Android-приложении. Браузерная доставка появится позже.</p>
          <label className="block text-sm">Напоминать заранее<select aria-label="За сколько напоминать" className={field} value={profile.reminder_minutes} disabled={busy} onChange={e=>saveSettings({reminder_minutes:Number(e.target.value)})}>{[0,5,15,30,60,1440].map(n=><option key={n} value={n}>{n===0?'В назначенное время':n===1440?'За сутки':`За ${n} минут`}</option>)}</select></label>
          <p className="text-sm text-slate-500">Часовой пояс: {profile.timezone}</p>
          <button className="text-sm text-emerald-700" disabled={busy} onClick={()=>saveSettings({timezone:Intl.DateTimeFormat().resolvedOptions().timeZone})}>Использовать часовой пояс устройства</button>
        </section>
        <section className={panel}>
          <h2 className="text-xl font-semibold">Вход и почта</h2>
          <p className="text-sm text-slate-500">{profile.email ? `${profile.email} — ${profile.email_verified?'подтверждена':'требует подтверждения'}`:'Почта не привязана. Для входа достаточно логина и пароля.'}</p>
          <p className="text-xs text-slate-500">Без подтверждённой почты восстановление забытого пароля по письму недоступно.</p>
          <label className="block text-sm">Текущий пароль<input aria-label="Текущий пароль аккаунта" type="password" autoComplete="current-password" className={field} value={password} onChange={e=>setPassword(e.target.value)}/></label>
          <label className="block text-sm">Код 2FA, если включена<input aria-label="Код 2FA аккаунта" autoComplete="one-time-code" className={field} value={factor} onChange={e=>setFactor(e.target.value)}/></label>
          <label className="block text-sm">Почта для привязки<input aria-label="Почта для привязки" type="email" className={field} value={email} onChange={e=>setEmail(e.target.value)}/></label>
          <button className={button} disabled={busy||!email||!password} onClick={()=>run(async()=>setMessage((await apiRequestEmail(email,password,factor)).message))}>Получить код подтверждения</button>
          <label className="block text-sm">Восьмизначный код из письма<input aria-label="Код подтверждения почты" inputMode="numeric" maxLength={8} className={field} value={emailCode} onChange={e=>setEmailCode(e.target.value)}/></label>
          <button className={button} disabled={busy||emailCode.length!==8} onClick={()=>run(async()=>{const t=await apiConfirmEmail(emailCode);tokens.set(t.access_token,t.refresh_token);setEmailCode('');await load();setMessage('Почта подтверждена. Вход доступен по логину и почте.');})}>Подтвердить почту</button>
        </section>
        <section className={panel}>
          <h2 className="text-xl font-semibold">Изменить пароль</h2>
          <p className="text-sm text-slate-500">Введите текущий пароль и код 2FA в блоке выше. После смены остальные сеансы завершатся.</p>
          <label className="block text-sm">Новый пароль<input aria-label="Новый пароль аккаунта" type="password" autoComplete="new-password" className={field} value={newPassword} onChange={e=>setNewPassword(e.target.value)}/></label>
          <label className="block text-sm">Повтор нового пароля<input aria-label="Повтор нового пароля" type="password" autoComplete="new-password" className={field} value={confirmation} onChange={e=>setConfirmation(e.target.value)}/></label>
          <button className={button} disabled={busy||!password||!newPassword} onClick={()=>run(async()=>{if(newPassword!==confirmation)throw Error('Пароли не совпадают');const t=await apiChangePassword(password,newPassword,factor);tokens.set(t.access_token,t.refresh_token);setNewPassword('');setConfirmation('');setMessage('Пароль изменён, другие сеансы завершены');})}>Изменить пароль</button>
        </section>
      </>}
      <SecuritySettings />
    </main>
  </div>;
}
