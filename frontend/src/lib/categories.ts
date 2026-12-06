import type { CalendarEvent } from '@/types';
export const SIMPLE_NOTE_COLOR = '#facc15';
export interface Category { name: string; color: string }
export const CATEGORY_COLORS = [51,102,153,204].flatMap(r => [51,102,153,204].flatMap(g => [51,102,153,204].map(b => '#' + [r,g,b].map(v=>v.toString(16).padStart(2,'0')).join(''))));
export const DEFAULT_CATEGORIES: Category[] = [
  {name:'Задача',color:'#3366cc'}, {name:'Работа',color:'#9966cc'},
  {name:'Учёба',color:'#cc9933'}, {name:'Отдых',color:'#339966'},
  {name:'Встреча',color:'#339999'}, {name:'Заметка',color:'#cc6633'},
];
export function eventCategory(e: CalendarEvent): Category {
  return {name: e.categoryName || ({meeting:'Встреча',task:'Задача',note:'Заметка'}[e.type]), color: e.categoryColor || ({meeting:'#339999',task:'#3366cc',note:'#cc6633'}[e.type])};
}
export function categoryStyle(e: CalendarEvent) {
  const color = eventCategory(e).color;
  return {backgroundColor: color + '22', borderColor: color};
}
