'use client';

import { apiFetchCategories, apiCreateCategory } from '@/lib/api';
import { CATEGORY_COLORS, DEFAULT_CATEGORIES, eventCategory, type Category } from '@/lib/categories';
import { useDialogFocus } from '@/hooks/useDialogFocus';
import { calendarDate } from '@/lib/calendarDate';

import { useState, useEffect } from 'react';
import type { CalendarEvent, EventType } from '@/types';

interface EventFormProps {
  initialDate?: string;
  event?: CalendarEvent | null;
  onSave: (event: Omit<CalendarEvent, 'id' | 'userId'>) => Promise<void>;
  onClose: () => void;
}

const TYPE_OPTIONS: { value: EventType; label: string }[] = [
  { value: 'meeting', label: 'Встреча' },
  { value: 'task',    label: 'Задача' },
  { value: 'note',    label: 'Заметка' },
];

export default function EventForm({ initialDate, event, onSave, onClose }: EventFormProps) {
  const [categories, setCategories] = useState<Category[]>(DEFAULT_CATEGORIES);
  const [category, setCategory] = useState<Category>(event ? eventCategory(event) : DEFAULT_CATEGORIES[0]);
  const [categoryQuery, setCategoryQuery] = useState('');
  const [categoryOpen, setCategoryOpen] = useState(false);
  const [newCategory, setNewCategory] = useState(false);
  const [categoryName, setCategoryName] = useState('');
  const [categoryColor, setCategoryColor] = useState(CATEGORY_COLORS[0]);
  const [categoriesReady, setCategoriesReady] = useState(false);
  useEffect(() => { let active = true; apiFetchCategories().then(items => { if(active) {setCategories(items);setCategoriesReady(true);} }).catch(err => {if(active)setError(err.message);}); return () => {active=false;}; }, []);
  const createCategory = async () => {
    setSaving(true); setError('');
    try {
      const created = await apiCreateCategory(categoryName.trim(), categoryColor);
      setCategories(items => [...items, created]);setCategory(created);setType('task');setNewCategory(false);setCategoryQuery('');setCategoryName('');
    } catch(err) {setError(err instanceof Error ? err.message : 'Ошибка создания категории');}
    finally {setSaving(false);}
  };
  const [title, setTitle]       = useState('');
  const [description, setDesc]  = useState('');
  const [date, setDate]         = useState(initialDate ?? calendarDate(new Date()));
  const [startTime, setStart]   = useState('');
  const [endTime, setEnd]       = useState('');
  const [type, setType]         = useState<EventType>('task');
  const [link, setLink]         = useState('');
  const [error, setError]       = useState('');

  useEffect(() => {
    if (event) {
      setCategory(eventCategory(event));
      setTitle(event.title);
      setDesc(event.description ?? '');
      setDate(event.date);
      setStart(event.startTime ?? '');
      setEnd(event.endTime ?? '');
      setType(event.type);
      setLink(event.link ?? '');
    }
  }, [event]);

  const [saving, setSaving] = useState(false);
  const dialogRef = useDialogFocus(true, onClose, saving);
  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (saving || !categoriesReady || newCategory) return;
    if (!title.trim()) { setError('Введите название'); return; }
    if (!date)          { setError('Выберите дату'); return; }
    if (!TYPE_OPTIONS.some(option => option.value === type)) { setError('Выберите тип события'); return; }
    if (endTime && (!startTime || endTime <= startTime)) {
      setError('Для окончания укажите начало. Конец должен быть позже начала.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await onSave({
        title: title.trim(),
        description: description.trim() || undefined,
        date,
        startTime: startTime || undefined,
        endTime: endTime || undefined,
        type,
        categoryName: category.name,
        categoryColor: category.color,
        link: link.trim() || undefined,
      });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Ошибка сохранения');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="mobile-dialog fixed inset-0 bg-black/40 flex items-center justify-center z-50 p-4">
      <div ref={dialogRef} role="dialog" aria-modal="true" aria-labelledby="record-form-title" className="bg-white rounded-2xl shadow-xl w-full max-w-md">
        {/* Шапка */}
        <div className="flex items-center justify-between px-6 py-4 border-b border-slate-100">
          <h2 id="record-form-title" className="font-semibold text-slate-800">
            {event ? 'Редактировать событие' : 'Новое событие'}
          </h2>
          <button aria-label="Закрыть" disabled={saving} onClick={onClose} className="p-1.5 rounded-lg hover:bg-slate-100 text-slate-400 transition-colors">
            <svg className="w-5 h-5" fill="none" stroke="currentColor" viewBox="0 0 24 24">
              <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        <form onSubmit={handleSubmit} className="p-6 flex flex-col gap-4">
          <fieldset disabled={saving || !categoriesReady} className="space-y-2">
            <legend className="text-sm font-medium mb-1">Категория</legend>
            <div className="relative" onBlur={e=>{if(!e.currentTarget.contains(e.relatedTarget)){setCategoryOpen(false);setCategoryQuery('');}}}>
              <div className="flex items-center border rounded-xl px-3" style={{borderColor:category.color}}>
                <span className="h-3 w-3 rounded shrink-0" style={{backgroundColor:category.color}} />
                <input role="combobox" aria-label="Категория" aria-expanded={categoryOpen} aria-controls="category-options" aria-autocomplete="list" value={categoryOpen ? categoryQuery : category.name} onFocus={()=>setCategoryOpen(true)} onChange={e=>{setCategoryQuery(e.target.value);setCategoryOpen(true);}} onKeyDown={e=>{if(e.key==='Escape'){setCategoryOpen(false);setCategoryQuery('');} if(e.key==='Enter' && categoryOpen){e.preventDefault();const c=categories.find(c=>c.name.toLocaleLowerCase().includes(categoryQuery.toLocaleLowerCase()));if(c){setCategory(c);setType(c.name==='Встреча'?'meeting':c.name==='Заметка'?'note':'task');setCategoryOpen(false);setCategoryQuery('');}}}} placeholder={category.name} className="w-full bg-transparent p-2 text-sm focus:outline-none" />
                <button type="button" aria-label="Показать категории" onClick={()=>setCategoryOpen(!categoryOpen)} className="px-2">⌄</button>
              </div>
              {categoryOpen && <ul id="category-options" role="listbox" aria-label="Категории" className="absolute z-10 w-full bg-white border border-slate-200 shadow-lg rounded-xl mt-1 max-h-48 overflow-auto p-1">
                {categories.filter(c=>c.name.toLocaleLowerCase().includes(categoryQuery.toLocaleLowerCase())).map(c=><li key={c.name} role="option" aria-selected={category.name===c.name}>
                  <button type="button" onClick={()=>{setCategory(c);setType(c.name==='Встреча'?'meeting':c.name==='Заметка'?'note':'task');setCategoryOpen(false);setCategoryQuery('');}} className="flex items-center gap-2 w-full text-left px-3 py-2 rounded-lg hover:bg-slate-100"><span className="h-3 w-3 rounded" style={{backgroundColor:c.color}} />{c.name}</button>
                </li>)}
                {!categories.some(c=>c.name.toLocaleLowerCase().includes(categoryQuery.toLocaleLowerCase())) && <li className="p-2 text-sm text-slate-500">Категория не найдена. Создайте свою ниже.</li>}
              </ul>}
            </div>
            <button type="button" onClick={()=>setNewCategory(!newCategory)} className="text-sm text-emerald-600">{newCategory ? 'Отмена создания категории' : '+ Новая категория'}</button>
            {newCategory && <div className="space-y-2 border rounded-xl p-3">
              <input aria-label="Название категории" maxLength={80} value={categoryName} onChange={e=>setCategoryName(e.target.value)} placeholder="Название категории" className="w-full border rounded-lg p-2" />
              <div role="group" aria-label="64 цвета категории" className="grid grid-cols-4 min-[400px]:grid-cols-6 sm:grid-cols-8 gap-1">
                {CATEGORY_COLORS.map(color=><button type="button" key={color} aria-label={`Цвет ${color}`} aria-pressed={categoryColor===color} onClick={()=>setCategoryColor(color)} className="h-6 rounded border-2" style={{backgroundColor:color,borderColor:categoryColor===color?'var(--color-text, #fff)':'transparent'}}>{categoryColor===color?'✓':''}</button>)}
              </div>
              <button type="button" disabled={!categoryName.trim()} onClick={createCategory} className="text-sm text-emerald-600">Создать категорию</button>
            </div>}
          </fieldset>

          {/* Название */}
          <div>
            <label htmlFor="event-title" className="block text-sm font-medium text-slate-700 mb-1">Название *</label>
            <input
              id="event-title"
              value={title}
              onChange={e => setTitle(e.target.value)}
              placeholder="Например: Встреча с командой"
              className="w-full px-4 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400"
            />
          </div>

          {/* Описание */}
          <div>
            <label htmlFor="event-description" className="block text-sm font-medium text-slate-700 mb-1">Описание</label>
            <textarea
              id="event-description"
              value={description}
              onChange={e => setDesc(e.target.value)}
              placeholder="Дополнительные детали..."
              rows={2}
              className="w-full px-4 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400 resize-none"
            />
          </div>

          {/* Дата + время */}
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            <div className="col-span-2 sm:col-span-1">
              <label htmlFor="event-date" className="block text-sm font-medium text-slate-700 mb-1">Дата *</label>
              <input
                id="event-date"
              type="date"
                value={date}
                onChange={e => setDate(e.target.value)}
                className="w-full px-3 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400"
              />
            </div>
            <div>
              <label htmlFor="event-start" className="block text-sm font-medium text-slate-700 mb-1">Начало</label>
              <input
                type="time"
                id="event-start"
              value={startTime}
                onChange={e => setStart(e.target.value)}
                className="w-full px-3 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400"
              />
            </div>
            <div>
              <label htmlFor="event-end" className="block text-sm font-medium text-slate-700 mb-1">Конец</label>
              <input
                type="time"
                id="event-end"
              value={endTime}
                onChange={e => setEnd(e.target.value)}
                className="w-full px-3 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400"
              />
            </div>
          </div>

          {/* Ссылка */}
          <div>
            <label htmlFor="event-link" className="block text-sm font-medium text-slate-700 mb-1">Ссылка</label>
            <input
              id="event-link"
              type="url"
              value={link}
              onChange={e => setLink(e.target.value)}
              placeholder="https://meet.google.com/..."
              className="w-full px-4 py-2.5 border border-slate-200 rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-emerald-400"
            />
          </div>

          {error && (
            <p role="alert" className="text-red-500 text-sm bg-red-50 px-3 py-2 rounded-lg">{error}</p>
          )}

          {/* Кнопки */}
          <div className="flex gap-3 pt-1">
            <button
              type="button"
              disabled={saving} onClick={onClose}
              className="flex-1 py-2.5 border border-slate-200 text-slate-600 text-sm font-medium rounded-xl hover:bg-slate-50 transition-colors"
            >
              Отмена
            </button>
            <button
              type="submit" disabled={saving || !categoriesReady || newCategory}
              className="flex-1 py-2.5 bg-emerald-500 hover:bg-emerald-600 text-white text-sm font-medium rounded-xl transition-colors"
            >
              {event ? 'Сохранить' : 'Создать'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
