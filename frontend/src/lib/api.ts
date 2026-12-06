/**
 * api.ts — HTTP-клиент для работы с бэкендом.
 *
 * - Автоматически добавляет Bearer-токен из localStorage
 * - При 401 пытается обновить токен через refresh
 * - Маппер snake_case → camelCase для типов фронтенда
 */

import { calendarDate } from './calendarDate';
import type { CalendarEvent, Note, Notification } from '@/types';

const BASE_URL = process.env.NEXT_PUBLIC_API_URL ?? 'http://localhost:8000';

// ── Хранение токенов ──────────────────────────────────────────────────────────

function createSessionId(): string {
  return crypto.getRandomValues(new Uint32Array(4)).join('-');
}

// Short-lived factor recovery proof stays only in this tab's memory.
export const factorRecovery = { token: '' };

export const tokens = {
  getAccess:   () => (typeof window !== 'undefined' ? localStorage.getItem('access_token')  : null),
  getRefresh:  () => (typeof window !== 'undefined' ? localStorage.getItem('refresh_token') : null),
  hasSession: () => Boolean(tokens.getAccess() || tokens.getRefresh()),
  set: (access: string, refresh: string) => {
    factorRecovery.token = '';
    localStorage.setItem('access_token',  access);
    localStorage.setItem('refresh_token', refresh);
    localStorage.setItem('auth_session', createSessionId());
  },
  clear: () => {
    factorRecovery.token = '';
    localStorage.removeItem('access_token');
    localStorage.removeItem('refresh_token');
    localStorage.removeItem('auth_session');
  },
};

// ── Базовый fetch ─────────────────────────────────────────────────────────────

export type ApiErrorKind = 'network' | 'timeout' | 'http' | 'auth' | 'session-changed' | 'protocol';

export class ApiError extends Error {
  constructor(public readonly kind: ApiErrorKind, message: string, public readonly status?: number) {
    super(message);
    this.name = 'ApiError';
  }
}

type SessionSnapshot = { access: string | null; refresh: string | null; id: string | null };
type ApiResponse = { status: number; ok: boolean; data: any };

function sessionSnapshot(): SessionSnapshot {
  const access = tokens.getAccess();
  const refresh = tokens.getRefresh();
  let id = typeof window === 'undefined' ? null : localStorage.getItem('auth_session');
  if (!id && (access || refresh)) {
    id = createSessionId();
    localStorage.setItem('auth_session', id);
  }
  return { access, refresh, id };
}

function assertSession(session: SessionSnapshot) {
  if (sessionSnapshot().id !== session.id) {
    throw new ApiError('session-changed', 'Сеанс изменился. Повторите действие.');
  }
}

function unchanged(session: SessionSnapshot) {
  const current = sessionSnapshot();
  return current.id === session.id && current.access === session.access && current.refresh === session.refresh;
}

function expireSession(session: SessionSnapshot): never {
  assertSession(session);
  if (unchanged(session)) {
    tokens.clear();
    if (typeof window !== 'undefined') {
      window.location.assign(`${process.env.NEXT_PUBLIC_APP_BASE_PATH ?? ''}/auth/`);
    }
  }
  throw new ApiError('auth', 'Сессия истекла. Войдите снова.', 401);
}

async function fetchWithTimeout(url: string, options: RequestInit, timeoutMs: number): Promise<ApiResponse> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, { ...options, signal: controller.signal });
    let data;
    // Keep the timer alive while reading the body as well as waiting for headers.
    const body = response.status === 204 ? '' : await response.text();
    if (!body && response.ok && response.status !== 204) {
      throw new ApiError('protocol', 'Сервер вернул пустой ответ. Повторите попытку.');
    }
    try { data = body ? JSON.parse(body) : undefined; }
    catch {
      if (response.ok) throw new ApiError('protocol', 'Сервер вернул некорректный ответ. Повторите попытку.');
    }
    return { status: response.status, ok: response.ok, data };
  } catch (error) {
    if (controller.signal.aborted) {
      throw new ApiError('timeout', 'Сервер не ответил вовремя. Повторите попытку.');
    }
    if (error instanceof ApiError) throw error;
    const tailnetHint = /^https:\/\/[^/]+\.ts\.net\/?$/.test(BASE_URL)
      ? ' Если на устройстве включён Tailscale, проверьте разрешение «Локальная сеть» для этого сайта в настройках браузера.'
      : '';
    throw new ApiError('network', 'Не удалось связаться с сервером. Проверьте подключение и повторите попытку.' + tailnetHint);
  } finally { clearTimeout(timer); }
}

function httpError(res: ApiResponse): ApiError {
  const detail = res.data?.detail;
  let message: string;
  if (typeof detail === 'string') {
    message = detail;
  } else if (Array.isArray(detail)) {
    // FastAPI validation error: [{loc, msg, type}, ...]
    message = detail.map((d: { msg?: string; loc?: string[] }) =>
      `${d.loc?.slice(1).join('.') ?? ''}: ${d.msg ?? ''}`
    ).join(' | ');
  } else {
    message = `Ошибка ${res.status}`;
  }
  return new ApiError('http', message, res.status);
}

let refreshFlight: { session: SessionSnapshot; promise: Promise<SessionSnapshot> } | null = null;

async function refreshSession(session: SessionSnapshot): Promise<SessionSnapshot> {
  assertSession(session);
  if (!unchanged(session)) return sessionSnapshot();
  if (!session.refresh) return expireSession(session);
  if (refreshFlight?.session.id === session.id && refreshFlight.session.refresh === session.refresh) {
    return refreshFlight.promise;
  }
  const promise = (async () => {
    const res = await fetchWithTimeout(`${BASE_URL}/api/auth/refresh`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: session.refresh }),
    }, 20000);
    assertSession(session);
    if (!unchanged(session)) return sessionSnapshot();
    if (res.status === 401) return expireSession(session);
    if (!res.ok) throw httpError(res);
    if (typeof res.data?.access_token !== 'string' || !res.data.access_token ||
        typeof res.data?.refresh_token !== 'string' || !res.data.refresh_token) {
      throw new ApiError('protocol', 'Не удалось прочитать обновлённую сессию. Повторите попытку.');
    }
    // A refresh keeps the session identity. Login and MFA replacement create a new one.
    localStorage.setItem('access_token', res.data.access_token);
    localStorage.setItem('refresh_token', res.data.refresh_token);
    return sessionSnapshot();
  })();
  refreshFlight = { session, promise };
  try { return await promise; }
  finally { if (refreshFlight?.promise === promise) refreshFlight = null; }
}

async function request<T>(path: string, options: RequestInit = {}, authenticated = true): Promise<T> {
  let session = sessionSnapshot();
  if (authenticated && !session.access) session = await refreshSession(session);
  const method = (options.method ?? 'GET').toUpperCase();
  const read = method === 'GET';
  const modelRequest = path === '/api/ai/analyze';
  const maxAttempts = read && !modelRequest ? 3 : 1;
  let refreshed = false;
  let attempt = 0;
  while (true) {
    if (authenticated) assertSession(session);
    const headers = new Headers(options.headers);
    if (options.body != null && !headers.has('Content-Type') && typeof options.body === 'string') {
      headers.set('Content-Type', 'application/json');
    }
    if (authenticated && session.access) headers.set('Authorization', `Bearer ${session.access}`);
    let res: ApiResponse;
    try {
      res = await fetchWithTimeout(`${BASE_URL}${path}`, { ...options, headers },
        read && !modelRequest ? 15000 : path.startsWith('/api/auth/') ? 20000 : 120000);
    } catch (error) {
      if (authenticated) assertSession(session);
      if (!(error instanceof ApiError) || !['network', 'timeout'].includes(error.kind) ||
          ++attempt >= maxAttempts) throw error;
      await new Promise(resolve => setTimeout(resolve, attempt === 1 ? 250 : 750));
      continue;
    }
    if (authenticated) assertSession(session);
    if (authenticated && res.status === 401 && !refreshed) {
      session = await refreshSession(session);
      refreshed = true;
      if (read) continue;
      // Mutations may have side effects. Let the user submit again after recovery.
      throw new ApiError('http', `${httpError(res).message} Сессия обновлена. Повторите действие.`, 401);
    }
    if ([502, 503, 504].includes(res.status) && ++attempt < maxAttempts) {
      await new Promise(resolve => setTimeout(resolve, attempt === 1 ? 250 : 750));
      continue;
    }
    if (!res.ok) throw httpError(res);
    return res.data as T;
  }
}

export type AgentProposal = { id: string; changes: {
  action: 'create' | 'update' | 'delete'; kind: 'event' | 'note'; entry_id: number | null;
  before: Record<string, string | null> | null; after: Record<string, string | null> | null;
}[] };

export async function apiAgentChat(message: string, mode: 'advice' | 'propose'): Promise<{ reply: string; proposal?: AgentProposal }> {
  return request('/api/agent/chat', {
    method: 'POST',
    body: JSON.stringify({ message, mode }),
  });
}

export function previewSchedule(file: File) {
  return request<{ proposal: AgentProposal | null; errors: { row: number; error: string }[] }>('/api/agent/import', {
    method: 'POST', headers: { 'Content-Type': 'application/octet-stream' }, body: file,
  });
}

export function confirmAgentProposal(proposal_id: string) {
  return request<{ applied: number }>('/api/agent/confirm', { method: 'POST', body: JSON.stringify({ proposal_id }) });
}

// ── Маппер: ответ бэкенда → тип фронтенда ────────────────────────────────────

function mapEvent(e: Record<string, unknown>): CalendarEvent {
  const trimTime = (t: string | null | undefined) => t ? t.slice(0, 5) : undefined;
  return {
    id:          e.id          as number,
    userId:      e.user_id     as number,
    categoryName: e.category_name as string | undefined,
    categoryColor: e.category_color as string | undefined,
    title:       e.title       as string,
    description: e.description as string | undefined,
    date:        e.date        as string,
    startTime:   trimTime(e.start_time as string),
    endTime:     trimTime(e.end_time   as string),
    type:        e.type        as CalendarEvent['type'],
    link:        e.link        as string | undefined,
  };
}

function mapNote(n: Record<string, unknown>): Note {
  return {
    id:        n.id         as number,
    userId:    n.user_id    as number,
    title:     !n.title || n.title === 'Без названия' ? String(n.text || '').slice(0,512) : n.title as string,
    text:      !n.title || n.title === 'Без названия' ? (String(n.text || '').length > 512 ? String(n.text) : '') : n.text as string,
    date:      n.date       as string | undefined,
    time:      typeof n.time === 'string' ? n.time.slice(0, 5) : undefined,
    createdAt: n.created_at as string,
  };
}

// ── AUTH ──────────────────────────────────────────────────────────────────────

export interface AuthResult {
  recovery_token?: string | null;
  access_token: string;
  refresh_token: string;
}

export type LoginResult = AuthResult | { mfa_required: true; challenge_token: string };
export function apiForgotPassword(email: string): Promise<{ message: string }> {
  return request('/api/auth/password/forgot', { method: 'POST', body: JSON.stringify({ email }) }, false);
}
export function apiResetPassword(token: string, new_password: string): Promise<{ message: string }> {
  return request('/api/auth/password/reset', { method: 'POST', body: JSON.stringify({ token, new_password }) }, false);
}
export interface MfaStatus { enabled: boolean; recovery_codes_remaining: number }
export function apiMfaStatus(): Promise<MfaStatus> {
  return request('/api/auth/mfa/status');
}
export function apiMfaSetup(password: string): Promise<{ secret: string; otpauth_uri: string }> {
  return request('/api/auth/mfa/setup', { method: 'POST', body: JSON.stringify({ password }) });
}
export function apiMfaEnable(code: string): Promise<AuthResult & { recovery_codes: string[] }> {
  return request('/api/auth/mfa/enable', { method: 'POST', body: JSON.stringify({ code }) });
}
export function apiMfaDisable(password: string, code: string): Promise<AuthResult> {
  return request('/api/auth/mfa/disable', { method: 'POST', body: JSON.stringify({ password, code }) });
}
export function apiMfaVerify(challenge_token: string, code: string): Promise<AuthResult> {
  return request('/api/auth/mfa/verify', { method: 'POST', body: JSON.stringify({ challenge_token, code }) }, false);
}

export async function apiRegister(username: string, name: string, password: string): Promise<AuthResult> {
  return request<AuthResult>('/api/auth/register', {
    method: 'POST',
    body: JSON.stringify({ username, name: name || username, password }),
  }, false);
}

export async function apiLogin(identifier: string, password: string): Promise<LoginResult> {
  return request<LoginResult>('/api/auth/login', {
    method: 'POST',
    body: JSON.stringify({ identifier, password }),
  }, false);
}

export interface UserProfile {
  id: number;
  username: string;
  email: string | null;
  email_verified: boolean;
  name: string;
  avatar_url?: string;
  theme: 'light' | 'dark' | 'system';
  timezone: string;
  reminders_enabled: boolean;
  reminder_minutes: number;
}

export async function apiGetMe(): Promise<UserProfile> {
  const user = await request<UserProfile>('/api/auth/me');
  if(user.theme) {
    const { applyTheme } = await import('./theme');
    applyTheme(user.theme);
  }
  return user;
}

export function apiUpdateAccount(data: Partial<UserProfile> & { password?: string; code?: string }): Promise<UserProfile> {
  return request('/api/account', { method: 'PATCH', body: JSON.stringify(data) });
}
export function apiChangePassword(password: string, new_password: string, code: string): Promise<AuthResult> {
  return request('/api/account/password', { method: 'POST', body: JSON.stringify({ password, new_password, code }) });
}
export function apiRequestEmail(email: string, password: string, code: string): Promise<{ message: string }> {
  return request('/api/account/email/request', { method: 'POST', body: JSON.stringify({ email, password, code }) });
}
export function apiConfirmEmail(code: string): Promise<AuthResult> {
  return request('/api/account/email/confirm', { method: 'POST', body: JSON.stringify({ code }) });
}
export function apiAvatar(file?: File): Promise<UserProfile> {
  return request('/api/account/avatar', file ? { method: 'PUT', body: file, headers: { 'Content-Type': 'application/octet-stream' } } : { method: 'DELETE' });
}

// ── EVENTS ────────────────────────────────────────────────────────────────────

export async function apiFetchEvents(fromDate?: string, toDate?: string): Promise<CalendarEvent[]> {
  const params = new URLSearchParams();
  if (fromDate) params.set('from_date', fromDate);
  if (toDate)   params.set('to_date',   toDate);
  const qs = params.toString();
  const raw = await request<Record<string, unknown>[]>(`/api/events${qs ? `?${qs}` : ''}`);
  return raw.map(mapEvent);
}

export async function apiCreateEvent(data: Omit<CalendarEvent, 'id' | 'userId'>): Promise<CalendarEvent> {
  const body = {
    title:       data.title,
    description: data.description,
    date:        data.date,
    start_time:  data.startTime ?? null,
    end_time:    data.endTime   ?? null,
    category_name: data.categoryName,
    category_color: data.categoryColor,
    type:        data.type,
    link:        data.link ?? null,
  };
  const raw = await request<Record<string, unknown>>('/api/events', {
    method: 'POST',
    body: JSON.stringify(body),
  });
  return mapEvent(raw);
}

export async function apiUpdateEvent(id: number, data: Partial<Omit<CalendarEvent, 'id' | 'userId'>>): Promise<CalendarEvent> {
  const body: Record<string, unknown> = {};
  if (data.categoryName !== undefined) body.category_name = data.categoryName;
  if (data.categoryColor !== undefined) body.category_color = data.categoryColor;
  if (data.title       !== undefined) body.title       = data.title;
  if ('description' in data) body.description = data.description ?? null;
  if (data.date        !== undefined) body.date        = data.date;
  if ('startTime' in data) body.start_time = data.startTime ?? null;
  if ('endTime' in data) body.end_time = data.endTime ?? null;
  if (data.type        !== undefined) body.type        = data.type;
  if ('link' in data) body.link = data.link ?? null;
  const raw = await request<Record<string, unknown>>(`/api/events/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
  return mapEvent(raw);
}

export async function apiDeleteEvent(id: number): Promise<void> {
  return request<void>(`/api/events/${id}`, { method: 'DELETE' });
}

// ── NOTES ─────────────────────────────────────────────────────────────────────

export async function apiFetchNotes(date?: string): Promise<Note[]> {
  const qs = date ? `?date=${date}` : '';
  const raw = await request<Record<string, unknown>[]>(`/api/notes${qs}`);
  return raw.map(mapNote);
}

export async function apiCreateNote(data: { title: string; text: string; date?: string; time?: string }): Promise<Note> {
  const body = { title: data.title, text: data.text, note_date: data.date ?? null, time: data.time || null };
  const raw = await request<Record<string, unknown>>('/api/notes', {
    method: 'POST',
    body: JSON.stringify(body),
  });
  return mapNote(raw);
}

export async function apiUpdateNote(id: number, data: { title?: string; text?: string; date?: string | null; time?: string | null }): Promise<Note> {
  const body: Record<string, unknown> = {};
  if (data.title !== undefined) body.title     = data.title;
  if (data.text  !== undefined) body.text      = data.text;
  if (data.date  !== undefined) body.note_date = data.date ?? null;
  if (data.time !== undefined) body.time = data.time || null;
  const raw = await request<Record<string, unknown>>(`/api/notes/${id}`, {
    method: 'PUT',
    body: JSON.stringify(body),
  });
  return mapNote(raw);
}

export async function apiDeleteNote(id: number): Promise<void> {
  return request<void>(`/api/notes/${id}`, { method: 'DELETE' });
}

// ── ANALYTICS ─────────────────────────────────────────────────────────────────

export interface AnalyticsData {
  total_events: number;
  by_type: { type: string; count: number }[];
  daily_activity: { date: string; count: number }[];
  total_notes: number;
}

export async function apiFetchAnalytics(from?: string, to?: string): Promise<AnalyticsData> {
  const params = new URLSearchParams();
  if (from) params.set('from', from);
  if (to)   params.set('to',   to);
  const qs = params.toString();
  return request<AnalyticsData>(`/api/analytics${qs ? `?${qs}` : ''}`);
}

// ── NOTIFICATIONS ─────────────────────────────────────────────────────────────

export async function apiFetchNotifications(): Promise<Notification[]> {
  const raw = await request<Record<string, unknown>[]>(`/api/notifications?today=${calendarDate(new Date())}`);
  return raw.map(n => ({
    id:        n.id         as number,
    userId:    n.user_id    as number,
    eventId:   n.event_id   as number | undefined,
    message:   n.message    as string,
    isRead:    n.is_read    as boolean,
    createdAt: n.send_at    as string,
  }));
}

export async function apiMarkNotificationRead(id: number): Promise<void> {
  return request<void>(`/api/notifications/${id}/read`, { method: 'PATCH' });
}

// ── AI ────────────────────────────────────────────────────────────────────────

export async function apiFetchAIAnalysis(): Promise<{ analysis: string }> {
  return request<{ analysis: string }>('/api/ai/analyze');
}

export function apiFetchCategories(): Promise<import('./categories').Category[]> {
  return request('/api/categories');
}
export function apiCreateCategory(name: string, color: string): Promise<import('./categories').Category> {
  return request('/api/categories', {method:'POST', body:JSON.stringify({name,color})});
}
