'use client';
import { eventCategory, categoryStyle } from '@/lib/categories';

import { calendarDate } from '@/lib/calendarDate';

import type { CalendarEvent } from '@/types';

interface WeekViewProps {
  currentDate: Date;
  events: CalendarEvent[];
  selectedDate: string;
  onSelectDate: (date: string) => void;
}

const WEEKDAYS = ['Пн', 'Вт', 'Ср', 'Чт', 'Пт', 'Сб', 'Вс'];



export default function WeekView({ currentDate, events, selectedDate, onSelectDate }: WeekViewProps) {
  // Найти понедельник текущей недели
  const getMonday = (d: Date) => {
    const dt = new Date(d);
    const day = dt.getDay();
    const diff = day === 0 ? -6 : 1 - day;
    dt.setDate(dt.getDate() + diff);
    dt.setHours(0, 0, 0, 0);
    return dt;
  };

  const monday = getMonday(currentDate);
  const todayStr = calendarDate(new Date());

  const weekDays = Array.from({ length: 7 }, (_, i) => {
    const d = new Date(monday);
    d.setDate(monday.getDate() + i);
    return d;
  });

  const fmt = (d: Date) => calendarDate(d);

  return (
    <div className="flex flex-col gap-2">
      {weekDays.map((day, i) => {
        const dateStr = fmt(day);
        const dayEvents = events.filter(e => e.date === dateStr);
        const isToday = dateStr === todayStr;
        const isSelected = dateStr === selectedDate;

        return (
          <button
            key={dateStr}
            aria-label={`${WEEKDAYS[i]} ${day.getDate()} — ${dateStr}`}
            data-date={dateStr}
              aria-pressed={isSelected}
              onClick={() => onSelectDate(dateStr)}
            className={`text-left flex gap-2 sm:gap-4 p-2 sm:p-3 rounded-xl cursor-pointer transition-all border ${
              isSelected
                ? 'bg-emerald-50 border-emerald-200'
                : 'border-transparent hover:bg-slate-50'
            }`}
          >
            {/* День */}
            <div className="w-10 sm:w-16 shrink-0 flex flex-col items-center justify-start pt-0.5">
              <span className="text-xs text-slate-400">{WEEKDAYS[i]}</span>
              <span className={`w-8 h-8 flex items-center justify-center rounded-full text-sm font-semibold mt-0.5 ${
                isToday
                  ? 'bg-emerald-500 text-white'
                  : 'text-slate-700'
              }`}>
                {day.getDate()}
              </span>
            </div>

            {/* События */}
            <div className="min-w-0 flex-1 flex flex-col gap-1.5 min-h-[40px]">
              {dayEvents.length === 0 ? (
                <span className="text-xs text-slate-300 self-center mt-2">нет событий</span>
              ) : (
                dayEvents.map(ev => (
                  <div
                    key={ev.id}
                    style={categoryStyle(ev)} className={`flex items-center gap-2 px-3 py-1.5 rounded-lg border-l-2 text-sm `}
                  >
                    {ev.startTime && (
                      <span className="text-xs font-medium opacity-60 shrink-0">{ev.startTime}</span>
                    )}
                    <span className="font-medium truncate">{ev.title}</span>
                    <span className="ml-auto text-xs opacity-70 max-w-[40%] truncate">{eventCategory(ev).name}</span>
                  </div>
                ))
              )}
            </div>
          </button>
        );
      })}
    </div>
  );
}
