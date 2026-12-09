"""Build three evidence-based reports using the retained LR6 Word styles."""
from pathlib import Path
from copy import deepcopy
import json, re, math, textwrap, hashlib
from PIL import Image, ImageDraw, ImageFont
from docx import Document
from docx.shared import Inches, Pt, RGBColor
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.opc.constants import RELATIONSHIP_TYPE as RT

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / 'output/labs-7-9-2026-12-09'
TMP = ROOT / 'tmp/labs-7-9'
FIG = TMP / 'figures'
ART = ROOT / 'qa/labs79/artifacts'
for p in (OUT, FIG): p.mkdir(parents=True, exist_ok=True)
S = json.loads((ART/'summary.json').read_text(encoding='utf-8'))
REF = TMP/'reference.docx'
FONT = 'C:/Windows/Fonts/arial.ttf'
BOLD = 'C:/Windows/Fonts/arialbd.ttf'
PROJECT = 'https://github.com/gethubaboba/AI_Calendar_App_Personal'

def font(size=28, bold=False): return ImageFont.truetype(BOLD if bold else FONT, size)

def diagram(name, title, nodes, edges, height=800):
    im = Image.new('RGB',(1600,height),'white'); d = ImageDraw.Draw(im)
    d.text((40,22),title,font=font(34,True),fill='#172b24')
    coords = {}
    for key, x, y, w, h, heading, body in nodes:
        coords[key] = (x,y,w,h)
    for start,end,label in edges:
        x,y,w,h=coords[start]; xx,yy,ww,hh=coords[end]
        if abs(xx-x)>abs(yy-y):
            a=(x+w,y+h//2) if xx>x else (x,y+h//2)
            b=(xx,yy+hh//2) if xx>x else (xx+ww,yy+hh//2)
        else:
            a=(x+w//2,y+h) if yy>y else (x+w//2,y)
            b=(xx+ww//2,yy) if yy>y else (xx+ww//2,yy+hh)
        points_line=[a,b]
        label_pos=None
        if name=='erd-domain' and start=='users' and end=='proposals':
            a=(1020,192);b=(1350,770)
            points_line=[a,(1585,192),(1585,742),(1350,742),b];label_pos=(1505,335)
        if name=='erd-security' and start=='users' and end=='email':
            a=(490,200);b=(1350,110)
            points_line=[a,(520,200),(520,82),(1350,82),b];label_pos=(1090,82)
        d.line(points_line, fill='#52665c',width=4)
        before=points_line[-2]
        angle=math.atan2(b[1]-before[1],b[0]-before[0]); size=15
        points=[b,(b[0]-size*math.cos(angle-.45),b[1]-size*math.sin(angle-.45)),(b[0]-size*math.cos(angle+.45),b[1]-size*math.sin(angle+.45))]
        d.polygon(points,fill='#52665c')
        if label:
            mx,my=(a[0]+b[0])//2,(a[1]+b[1])//2
            if label_pos:mx,my=label_pos
            if name in ('business','activity') and label in ('валидно','да'):my-=48
            if name in ('business','activity') and label in ('уточнить','исправление'):my+=48
            bb=d.textbbox((0,0),label,font=font(22)); lw=bb[2]-bb[0]
            d.rectangle((mx-lw//2-4,my-16,mx+lw//2+4,my+18),fill='white')
            d.text((mx-lw//2,my-14),label,font=font(22),fill='#34493e')
    for key,x,y,w,h,heading,body in nodes:
        d.rounded_rectangle((x,y,x+w,y+h),radius=12,fill='#f3f7f5',outline='#537262',width=3)
        d.text((x+18,y+14),heading,font=font(29,True),fill='#143b2a')
        if body:
            d.line((x,y+56,x+w,y+56),fill='#b5c5bd',width=2)
            for i,line in enumerate(body.split('\n')):d.text((x+18,y+68+i*34),line,font=font(26),fill='#26352d')
    path=FIG/(name+'.png');im.save(path);return path

COMP = diagram('components','Компоненты приложения',[
 ('web',30,100,430,185,'Веб-клиент','Next.js / React / Tailwind\napi.ts, формы, календарь'),
 ('android',30,430,430,185,'Android-клиент','Kotlin / Jetpack Compose\nPlannerModel / CalendarApi'),
 ('api',590,100,430,185,'FastAPI','Auth, Events, Notes, Account\nJWT + Pydantic'),
 ('domain',590,430,430,185,'Сервисы','SQLAlchemy, напоминания\nпредпросмотр изменений'),
 ('db',1140,100,430,185,'PostgreSQL','Пользователи и записи\nмиграции Alembic'),
 ('ai',1140,430,430,185,'AI / MCP-интерфейс','JSON-RPC + /agent/chat\nLLM — необязательная часть'),
], [('web','api','HTTP JSON'),('android','api','HTTP JSON'),('api','db','ORM'),('api','domain',''),('domain','db','транзакции'),('domain','ai','')],700)

BUSINESS = diagram('business','Бизнес-процесс планирования личного дела',[
 ('need',30,110,440,140,'Потребность','Запланировать личное дело'),
 ('form',580,110,440,140,'Ввод записи','Дата, название, категория'),
 ('check',1130,110,440,140,'Проверка','Сессия и валидация полей'),
 ('error',1130,420,440,140,'Ошибка','Показать причину в форме'),
 ('store',580,420,440,140,'Сохранение','Транзакция + напоминание'),
 ('view',30,420,440,140,'Результат','Запись видна в календаре'),
], [('need','form',''),('form','check',''),('check','error','невалидно'),('check','store','валидно'),('store','view',''),('error','form','уточнить')],650)

ERD = diagram('erd-domain','ERD основных таблиц: реальные поля и связи',[
 ('users',580,100,440,185,'users','id PK, username UNIQUE\nemail?, name, auth_version'),
 ('events',30,400,440,220,'events','id PK, user_id FK\ndate, title, type\ncategory_name / color'),
 ('notes',580,400,440,220,'notes','id PK, user_id FK\ntitle, text, date?\ntime?'),
 ('categories',1130,400,440,220,'categories','id PK, user_id FK\nname, color\nUNIQUE(user_id, name)'),
 ('notifications',30,770,440,185,'notifications','id PK, event_id FK\nuser_id FK, send_at, is_read'),
 ('templates',580,770,440,185,'event_templates','id PK, user_id FK\ntitle, default_duration?'),
 ('proposals',1130,770,440,185,'agent_proposals','id PK, user_id FK\nchanges JSON, expires_at'),
], [('users','events','1 : N'),('users','notes','1 : N'),('users','categories','1 : N'),('events','notifications','1 : N'),('templates','events','0..1 : N'),('users','proposals','1 : N')],1050)

SECURITY = diagram('erd-security','Служебные таблицы безопасности и ограничения',[
 ('users',30,110,460,180,'users','id PK, username\nMFA и счётчики попыток'),
 ('mfa',590,110,440,180,'mfa_challenges','token_hash PK, user_id FK\nexpires_at, attempts'),
 ('email',1130,110,440,180,'email_verifications','token_hash PK\nuser_id FK UNIQUE'),
 ('reset',590,430,440,180,'password_reset_tokens','token_hash PK\nuser_id FK UNIQUE'),
 ('rate',30,430,460,180,'password_reset_rates','key PK, window_start\ncount, last_request_at'),
 ('slots',1130,430,440,180,'password_reset_mail_slots','id PK, owner?\nlease_until'),
], [('users','mfa','1 : N'),('users','email','1 : 0..1'),('users','reset','1 : 0..1')],700)

USECASE = diagram('usecase','Варианты использования: авторизованный владелец',[
 ('user',30,270,400,150,'Пользователь','Входит в собственный аккаунт'),
 ('auth',580,100,440,145,'UC1 Вход и аккаунт','Логин, пароль, MFA, тема'),
 ('calendar',1130,100,440,145,'UC2 Календарь','Создать / изменить / удалить'),
 ('notes',580,410,440,145,'UC3 Заметки','Короткие записи, дата, время'),
 ('stats',1130,410,440,145,'UC4 Аналитика и агент','Период; предпросмотр правок'),
], [('user','auth',''),('auth','calendar',''),('user','notes',''),('notes','stats','')],650)

# Use standard UML actor/ellipse notation for the use-case exhibit.
im=Image.new('RGB',(1600,760),'white');dr=ImageDraw.Draw(im)
dr.text((40,22),'Варианты использования «Умного Календаря»',font=font(34,True),fill='#172b24')
dr.rectangle((420,95,1565,715),outline='#537262',width=3)
dr.text((800,112),'Система «Умный Календарь»',font=font(28,True),fill='#18392b')
dr.ellipse((140,225,230,315),outline='#34493e',width=5)
dr.line((185,315,185,470),fill='#34493e',width=5);dr.line((100,365,270,365),fill='#34493e',width=5)
dr.line((185,470,115,565),fill='#34493e',width=5);dr.line((185,470,255,565),fill='#34493e',width=5)
dr.text((65,590),'Пользователь',font=font(29,True),fill='#18392b')
for x,y,text in [(490,185,'Вход и профиль'),(1030,185,'События и категории'),(490,390,'Заметки'),(1030,390,'Аналитика'),(760,570,'Ассистент и уведомления')]:
    dr.line((270,365,x,y+58),fill='#798a80',width=3)
    dr.ellipse((x,y,x+450,y+116),fill='#f3f7f5',outline='#537262',width=3)
    bb=dr.textbbox((0,0),text,font=font(27));dr.text((x+(450-bb[2])/2,y+41),text,font=font(27),fill='#18392b')
im.save(USECASE)

ACTIVITY = diagram('activity','Деятельность: создание записи и обработка ошибки',[
 ('start',30,110,440,150,'Начало','Открыть форму из календаря'),
 ('input',580,110,440,150,'Заполнение','Название, дата, время'),
 ('validation',1130,110,440,150,'Решение','Поля и права корректны?'),
 ('error',1130,430,440,150,'Нет','Сообщение; данные остаются'),
 ('save',580,430,440,150,'Да','POST /events → транзакция'),
 ('done',30,430,440,150,'Конец','Обновить список и закрыть'),
], [('start','input',''),('input','validation',''),('validation','error','нет'),('error','input','исправление'),('validation','save','да'),('save','done','201')],680)

CLASSES = diagram('classes','Классы клиентской части и зависимости',[
 ('page',30,110,450,190,'DashboardPage','events, selectedDate, view\nloadEvents(), handleSave()'),
 ('form',580,110,450,190,'EventForm','title, date, category\nhandleSubmit(), onSave()'),
 ('model',1130,110,440,190,'CalendarEvent','id, title, description?\ndate, type, categoryName?'),
 ('api',30,450,450,190,'api.ts','request(), tokens\napiCreateEvent(), mapEvent()'),
 ('android',580,450,450,190,'PlannerModel','records, draft, page\nedit(), save(), navigate()'),
 ('aapi',1130,450,440,190,'CalendarApi','records(), save(), notices()\nauthorized(), refreshLock'),
], [('page','form','содержит'),('form','model','данные'),('page','api','запросы'),('android','aapi','вызов'),('android','model','аналог Entry')],740)

OBJECTS = diagram('objects','Диаграмма объектов: учебный пример, не рабочие данные',[
 ('user',580,100,440,170,'u : User','id = 7\nusername = qa_example'),
 ('event',30,420,440,205,'e : Event','user_id = 7, title = Уборка\ndate = 2026-12-06\nstart_time = 09:00, end = null'),
 ('note',580,420,440,205,'n : Note','user_id = 7\ntitle = Купить хлеб\ntext = пустая строка'),
 ('category',1130,420,440,205,'c : Category','user_id = 7, name = Дом\ncolor = #3366cc\nснимок цвета хранится в e'),
], [('user','event','владеет'),('user','note','владеет'),('user','category','владеет')],720)

DEPLOY = diagram('deployment','Развёртывание опубликованной версии и локальный QA',[
 ('pages',30,100,450,190,'GitHub Pages','Статический web export\nHTML, JS, CSS'),
 ('client',580,100,450,190,'Браузер / Android','HTTPS к публичному API\nJWT пользователя'),
 ('proxy',1130,100,440,190,'Tailscale Funnel','/api/* → proxy :8010\nслужебные URL закрыты'),
 ('live',1130,440,440,190,'Рабочие контейнеры','FastAPI :8000 + PostgreSQL\nв этом задании не менялись'),
 ('qadb',580,440,450,190,'calendar-labs79','API :18080 + временная БД\nотдельная Docker-сеть'),
 ('qaweb',30,440,450,190,'Локальные проверки','Статика :18030 + Playwright\nBandit / coverage / k6'),
], [('pages','client','статика'),('client','proxy','HTTPS'),('proxy','live',''),('qaweb','qadb','QA')],740)

NAV = diagram('navigation','Навигация и основные пользовательские сценарии',[
 ('auth',30,110,440,160,'Вход','Регистрация / пароль / MFA'),
 ('calendar',580,110,440,160,'Календарь','Месяц / неделя / день'),
 ('editor',1130,110,440,160,'Редактор события','Категория + дата + время'),
 ('notes',30,450,440,160,'Заметки','Список, создание, правка'),
 ('account',580,450,440,160,'Аккаунт','Профиль, тема, безопасность'),
 ('analytics',1130,450,440,160,'Аналитика / Ассистент','Период / предпросмотр правок'),
], [('auth','calendar','вход'),('calendar','editor','создать'),('calendar','notes','переход'),('calendar','account','переход'),('account','analytics','переход')],710)

def pyramid():
    im=Image.new('RGB',(1600,640),'white');d=ImageDraw.Draw(im)
    d.polygon([(800,65),(1260,550),(340,550)],fill='#edf4ef',outline='#537262',width=4)
    d.line((575,300,1025,300),fill='#537262',width=3);d.line((455,425,1145,425),fill='#537262',width=3)
    for y,t in [(190,'UI / POM'),(340,'15 HTTP API'),(465,'63 backend + 18 client + 6 Android')]:
        bb=d.textbbox((0,0),t,font=font(30,True));d.text(((1600-bb[2])/2,y),t,font=font(30,True),fill='#18392b')
    d.text((60,585),'Числа обозначают тестовые сценарии разных наборов, а не проценты покрытия.',font=font(25),fill='#34493e')
    p=FIG/'pyramid.png';im.save(p);return p
PYRAMID=pyramid()

class Report:
    def __init__(self,n,topic):
        self.n=n;self.d=Document(REF);self.figure=0
        title_properties=deepcopy(self.d.paragraphs[0]._p.pPr)
        for el in list(self.d._element.body):
            if el.tag!=qn('w:sectPr'):self.d._element.body.remove(el)
        for sec in self.d.sections:
            for p in sec.footer.paragraphs:
                for r in p.runs:r.text=r.text.replace('ЛР6',f'ЛР{n}').replace('ЛР 6',f'ЛР {n}')
        self.d.core_properties.title=f'ПЧМИ. Лабораторная работа {n}. Умный Календарь'
        self.d.core_properties.author='Шибитов Николай'
        p=self.d.add_paragraph(style='Title');p._p.remove(p._p.pPr);p._p.insert(0,title_properties);p.alignment=WD_ALIGN_PARAGRAPH.CENTER;p.add_run(f'Отчёт по лабораторной работе {n}\n{topic}')
        p=self.d.add_paragraph();p.alignment=WD_ALIGN_PARAGRAPH.CENTER;p.add_run('Проект «Умный Календарь»\nШибитов Николай\n9 декабря 2026 г.')
    def p(self,text,style=None):
        p=self.d.add_paragraph(text,style=style);p.paragraph_format.widow_control=True;return p
    def h(self,text,level=1):return self.d.add_paragraph(text,style=f'Heading {level}')
    def table(self,headers,rows,widths=None):
        t=self.d.add_table(rows=1,cols=len(headers));t.autofit=False
        if widths:
            for col,w in zip(t.columns,widths):col.width=Inches(w)
        for c,h in zip(t.rows[0].cells,headers):c.text=str(h)
        for row in rows:
            for c,v in zip(t.add_row().cells,row):c.text=str(v)
        for i,row in enumerate(t.rows):
            for col_index,c in enumerate(row.cells):
                if widths:c.width=Inches(widths[col_index])
                tcPr=c._tc.get_or_add_tcPr();shd=OxmlElement('w:shd');shd.set(qn('w:fill'),'E7EDF1' if i==0 else ('F6F8F9' if i%2==0 else 'FFFFFF'));tcPr.append(shd)
                borders=OxmlElement('w:tcBorders')
                for edge in ['top','left','bottom','right']:
                    e=OxmlElement('w:'+edge);e.set(qn('w:val'),'single');e.set(qn('w:sz'),'4');e.set(qn('w:color'),'D9DFE1');borders.append(e)
                tcPr.append(borders)
                for p in c.paragraphs:
                    p.paragraph_format.space_after=Pt(3);p.paragraph_format.space_before=Pt(3);p.paragraph_format.line_spacing=1.05
                    for r in p.runs:r.font.name='Arial';r.font.size=Pt(8.7);r.bold=i==0
            trPr=row._tr.get_or_add_trPr();cant=OxmlElement('w:cantSplit');trPr.append(cant)
        repeat=OxmlElement('w:tblHeader');t.rows[0]._tr.get_or_add_trPr().append(repeat)
        self.p('') .paragraph_format.space_after=Pt(1)
        return t
    def image(self,path,caption,width=6.7):
        self.figure+=1;p=self.d.add_paragraph();p.alignment=WD_ALIGN_PARAGRAPH.CENTER;p.paragraph_format.keep_with_next=True
        p.add_run().add_picture(str(path),width=Inches(width))
        cap=self.p(f'Рисунок {self.figure}. {caption}');cap.alignment=WD_ALIGN_PARAGRAPH.CENTER
        for r in cap.runs:r.font.size=Pt(8.5)
    def link(self,label,url):
        p=self.d.add_paragraph();hyp=OxmlElement('w:hyperlink');hyp.set(qn('r:id'),p.part.relate_to(url,RT.HYPERLINK,is_external=True));r=OxmlElement('w:r');rp=OxmlElement('w:rPr');col=OxmlElement('w:color');col.set(qn('w:val'),'155E75');rp.append(col);r.append(rp);txt=OxmlElement('w:t');txt.text=label;r.append(txt);hyp.append(r);p._p.append(hyp)
    def sources(self,n):
        source_start=len(self.d.paragraphs)
        self.h('Источники и материалы')
        spec={7:'ПЧМИ ЛабРабота7 2024-2025.pdf, с. 2–3',8:'ПЧМИ ЛабРабота8 2026-2027.pdf, с. 3–6',9:'ПЧМИ ЛабРабота9 2026-2027.pdf, с. 3–9'}[n]
        self.p('[1] '+spec+'. Исходный файл предоставлен в папке ПЧМИ.')
        self.p('[2] Локальный код проекта: backend/, frontend/src/, android/app/src/; базовый коммит d23a5a9. Лабораторные изменения опубликованы в отдельной ветке codex/labs79-completion; основная версия не обновлялась.')
        self.p('[3] Результаты: qa/labs79/artifacts/summary.json, results.json, junit.xml, coverage.json, bandit.json, k6-summary.json, lighthouse-auth.json, html-validation.json.')
        self.link('[4] Личный репозиторий проекта',PROJECT)
        if n==7:
            self.link('[5] Bandit: настройки статического анализа','https://bandit.readthedocs.io/en/latest/config.html')
        elif n==8:
            self.link('[5] Playwright и axe-core: автоматическая проверка доступности','https://playwright.dev/docs/accessibility-testing')
            self.link('[6] Nu Html Checker: локальный валидатор','https://github.com/validator/validator')
        else:
            self.link('[5] Документация Playwright Test: отчётность','https://playwright.dev/docs/test-reporters')
            self.link('[6] Playwright и axe-core: автоматическая проверка доступности','https://playwright.dev/docs/accessibility-testing')
            self.link('[7] Grafana k6: пороги успешности','https://grafana.com/docs/k6/latest/using-k6/thresholds/')
            self.link('[8] Nu Html Checker: локальный валидатор','https://github.com/validator/validator')
            self.link('[9] Bandit: настройки статического анализа','https://bandit.readthedocs.io/en/latest/config.html')
        if n==9:
            for p in self.d.paragraphs[source_start+1:]:
                p.paragraph_format.space_after=Pt(2)
    def save(self):
        p=OUT/f'ПЧМИ_ЛР{self.n}_Шибитов.docx';self.d.save(p);return p

def provenance(r):
    r.p('Работа выполнена на существующем проекте: веб-клиент Next.js/React, Android на Kotlin/Jetpack Compose и FastAPI с PostgreSQL. Первый этап выполнен локально 6 декабря. 9 декабря пользователь разрешил отдельную лабораторную ветку и CI без деплоя. Публикация сайта, миграция рабочей базы и установка на личный телефон не выполнялись. Тестовые данные созданы только в отдельном контуре calendar-labs79; итоговые проверки не используют рабочие учётные записи.')


def completion(r):
    e=json.loads((ROOT/'qa/labs79/evidence/completion-2026-12-09.json').read_text(encoding='utf-8'))
    r.h('Дополнение от 9 декабря: закрытие недостающих проверок')
    r.p('Пользователь разрешил публикацию лабораторных изменений в отдельной ветке без деплоя. Ветка codex/labs79-completion содержит только QA, исправления доступности и документацию; сопутствующие локальные серверные настройки в неё не включены. Основная ветка и рабочая БД не изменялись.')
    r.table(['Проверка','Результат 9 декабря'],[
      ('Windows, Chromium/Firefox/mobile + Edge audit',f"{e['windows']['expected']} passed; failed/skipped/flaky = 0; {e['windows']['duration']/1000:.2f} с"),
      ('Linux Docker, Chromium/Firefox/mobile + HTTP',f"{e['linux']['expected']} passed; failed/skipped/flaky = 0; {e['linux']['duration']/1000:.2f} с; обычное сравнение снимков"),
      ('Официальный MCP Inspector',e['mcp']),
      ('Android CI',e['android']),
      ('Контроль качества в CI',e['quality']),
    ],[2.2,4.5])
    r.p('Первый удалённый прогон проверил исходную версию без исправлений: REG01–03 дали 9 отказов. Генерация Linux-кандидатов была отдельным явным действием; окончательный зелёный прогон не использует --update-snapshots. HTML/JUnit и вложения доступны в артефактах CI; исходные JSON и компактные доказательства сохранены в комплекте отчётов.')
    r.link('Красный CI: три дефекта исходной версии',e['red_url'])
    r.link('Зелёный CI: полный набор и принятые Linux-эталоны',e['green_url'])
    r.link('Исходники лабораторной ветки',PROJECT+'/tree/codex/labs79-completion')

R7=Report(7,'Реализация API и бизнес-логики серверного приложения')
R7.p('В «Умном Календаре» реализованы серверная бизнес-логика, хранение персональных записей и общий API для веб- и Android-клиентов. В работе сопоставлены фактический код и условия ЛР7, проверены основные контракты и добавлена изолированная инфраструктура контроля качества.')
R7.h('1 Цель и исходные материалы')
R7.p('Цель — реализовать серверное приложение и API, обеспечить валидацию и разграничение данных, подготовить клиентские проекты и автоматические проверки перед сборкой. Методические указания допускают выбор технологий, поэтому FastAPI не заменяется на Django, а нативный Android — на другой мобильный стек. Основание: [1], с. 2–3.')
provenance(R7)
R7.table(['Пункт ЛР7','Реализация проекта','Подтверждение'],[
 ('1–2. Сервер и основные сущности','FastAPI, SQLAlchemy, PostgreSQL; пользователи, события, заметки, категории','backend/models.py; routers/'),
 ('3. Документация API','OpenAPI формируется из схем и маршрутов; Swagger UI доступен на локальном API','main.py; schemas.py; /docs'),
 ('4. Первые экраны клиентов','Веб: вход и календарь. Android: сервер, авторизация, календарь','frontend/src/app; MainActivity.kt'),
 ('5. Автоматическая сборка','Существующие checks.yml/pages.yml и отдельный labs79.yml без деплоя','Новый CI опубликован в лабораторной ветке; ссылки приведены в дополнении'),
 ('6. Качество и тесты','Bandit, TypeScript, Android lint; backend/HTTP/UI-тесты','63 backend; 15 HTTP; покрытие 95,75%'),
 ('7. Отчёт и вклад','Код, проверки, схемы, история коммитов и авторство','Настоящий отчёт и артефакты qa/labs79'),
 ],[1.4,2.7,2.6])
R7.h('2 Архитектура и бизнес-процесс')
R7.p('Клиенты обмениваются с сервером JSON по HTTP. Роутер получает пользователя из JWT, валидирует тело запроса через Pydantic и работает с ORM-сессией SQLAlchemy. После успешной транзакции клиент обновляет локальный список. Для обычного календаря модель ИИ не требуется: её отсутствие не блокирует события, заметки и аналитику.')
R7.image(COMP,'Компоненты и зависимости существующей реализации; блок AI является необязательным.')
R7.image(BUSINESS,'Создание записи: ошибка возвращает пользователя в заполненную форму, успешная проверка приводит к сохранению.')
R7.h('3 Модель данных и инварианты')
R7.p('Источником фактической схемы служит backend/models.py и цепочка Alembic 0001–0007. Ранние учебные материалы могут содержать проектные поля, которых нет в текущей ORM; такие поля не включались в отчёт как реализованные. Основные доменные связи показаны на рисунке ниже.')
R7.image(ERD,'Основные таблицы. Связи users → event_templates и users → notifications также задаются FK; категория события хранится снимком, без FK в categories.')
R7.table(['Сущность','Ключевые ограничения'],[
 ('User','Уникальный username; подтверждение почты отдельно от её наличия; пароль хранится как хеш.'),
 ('Event','Название и дата обязательны; окончание требует начала и должно быть позже него в тот же день.'),
 ('Note','Допускается название без описания; пустая/пробельная запись отклоняется. Для времени требуется дата.'),
 ('Category','Готовые категории и личные пользовательские категории; цвет выбирается из 64 допустимых значений.'),
 ('Notification','Связана с событием и владельцем; изменение записи синхронизирует напоминание.'),
 ('Template / AgentProposal','Шаблон проверяется по владельцу; предложение агента ограничено сроком действия и применяется однократно.'),
 ],[1.4,5.3])
R7.p('Событие хранит category_name/category_color как снимок выбранной категории. Поэтому связь с личным справочником проверяется в приложении, а не внешним ключом. Для старых событий без снимка цвет и подпись восстанавливаются по legacy-полю type. Этот вариант сохраняет совместимость аналитики и импорта расписания.')
R7.h('4 Основные маршруты API')
R7.table(['Метод и маршрут','Назначение','Основные ответы'],[
 ('POST /api/auth/register','Регистрация с уникальным логином','201; 409/422 при конфликте или ошибке'),
 ('POST /api/auth/login','Вход по логину/подтверждённой почте, при необходимости MFA','200; 401 при отказе'),
 ('POST /api/auth/refresh','Обновление пары токенов','200; 401 при недействительной сессии'),
 ('GET /api/events','Список с from_date/to_date','200; 401 без сессии'),
 ('POST /api/events','Создание записи и напоминания','201; 422 при неверных полях'),
 ('PUT/DELETE /api/events/{id}','Изменение/удаление своей записи','200/204; 404 для чужой или отсутствующей'),
 ('GET/POST /api/notes','Чтение и создание заметок','200/201; 422 для пустой записи'),
 ('PUT/DELETE /api/notes/{id}','Правка/удаление своей заметки','200/204; 404 вне области владельца'),
 ('GET/POST /api/categories','Готовые и свои категории; создание категории','200/201; 409 дубликат; 422 цвет'),
 ('GET /api/analytics','Статистика по периоду','200; данные только текущего пользователя'),
 ('GET /api/notifications','Уведомления до выбранного дня','200; отметка прочтения через PATCH'),
 ('POST /api/agent/mcp','Подмножество MCP/JSON-RPC: initialize, ping, tools','JSON-RPC result/error; 400 parse/invalid request'),
 ],[2.2,2.7,1.8])
R7.p('Типовые тела: событие — {title, date, start_time?, end_time?, type, category_name?, category_color?}; заметка — {title, text?, note_date?, time?}. Результаты включают числовой id и user_id. Ошибки 422 содержат объяснение в detail; 404 не раскрывает существование чужой записи. Продукт не имеет административных ролей и общей пагинации: для календаря применяется фильтр диапазона дат. Поэтому 403 и номера страниц не изображаются как существующая функциональность.')
R7.h('5 Аутентификация, сессии и защита данных')
R7.p('Сервер определяет владельца через get_current_user, а не из переданного клиентом user_id. CRUD-запросы ограничиваются владельцем. Веб хранит сессию в localStorage, Android использует Credentials; конкурентное обновление токенов сериализуется. Временный сетевой сбой не должен стирать сессию. Автоматически повторяются безопасные чтения; мутации после неопределённого сетевого результата не отправляются повторно без действия пользователя.')
R7.p('В проекте дополнительно реализованы TOTP, резервные коды, отзыв сессий, привязка подтверждённой почты и восстановление пароля. Служебные токены хранятся в виде хешей; почтовый транспорт тестируется подменой. Проверки ЛР не отправляли настоящие письма и не использовали реальные токены пользователей. Локальный тестовый ключ и пароль БД являются одноразовыми данными изолированного контура.')
R7.h('6 Проверки качества и воспроизводимость')
R7.table(['Проверка','Фактический результат','Граница вывода'],[
 ('Backend unittest','63 теста успешно; временная PostgreSQL, миграции до 0007','Не является нагрузочным или пользовательским исследованием'),
 ('HTTP API','15 сетевых сценариев Playwright request успешно','401, 400, 404, 409, 422 и успешные CRUD-контракты'),
 ('Покрытие критичных модулей','428 из 447 строк; 95,75%','Только события, заметки, схемы, предложения агента, политика паролей'),
 ('Bandit','0 medium/high, 3 low-кандидата','Нужен контекстный разбор, а не вывод «уязвимостей нет»'),
 ('Клиенты','18 тестов API-клиента; существующий Android-набор — 6 JVM-тестов','Не заменяет испытание на физическом телефоне'),
 ],[1.6,2.7,2.4])
R7.p('Bandit отмечает строку запрещённого ключа по умолчанию (B105) и импорт/вызов subprocess в почтовом сервисе (B404/B603). Ключ по умолчанию отвергается при старте; subprocess запускает фиксированный исполняемый файл без shell и передаёт данные через stdin с ограничением времени. Находки не скрыты: полный JSON сохранён; порог CI установлен на medium/high. Инструмент не заменяет ручной анализ безопасности.')
R7.p('Команды: docker compose -f qa/labs79/compose.yml up -d --build --wait; затем npm ci и npm test из qa/labs79. Подробный порядок подготовки статики, браузеров и отчётов находится в qa/labs79/README.md. Окружение использует отдельную Docker-сеть и временную БД в tmpfs; рабочие planner_* не останавливались.')
R7.h('7 CI, история проекта и личный вклад')
R7.p('Существующие GitHub Actions проверяют backend и Android, pages.yml публикует веб только из main. Новый labs79.yml в лабораторной ветке выполняет Bandit → backend/coverage → тесты и типы frontend → сборку → браузеры Docker → MCP Inspector/Lighthouse/Nu/k6 → артефакты. Отдельная Android-задача сначала выполняет unit-тесты и lint, затем упаковывает APK. Публикации приложения нет; фактические результаты и ссылки приведены в дополнении от 9 декабря.')
R7.link('Существующий успешный CI выпуска 2.1',PROJECT+'/actions/runs/47674208386')
R7.table(['Коммит/изменения','Авторство и вклад'],[
 ('e071191','Nikolay: управление аккаунтом, подтверждение почты, темы, Android-напоминания.'),
 ('327f7e0','Nikolay: документация выпуска и корректировка мобильной формы заметки.'),
 ('d23a5a9','Nikolay: категории, короткие заметки и мобильные уведомления, выпуск 2.1.'),
 ('Лабораторная ветка','Шибитов Николай при помощи AI-ассистента: тестовая инфраструктура, доступность и отчёты. f7be1f4 — воспроизведение дефектов; 30ba2e0 — сравнение принятых Linux-эталонов.'),
 ],[1.6,5.1])
R7.h('8 Вывод')
R7.p('Серверная часть ЛР7 реализована на выбранном стеке и обслуживает оба клиента. Проверки подтверждают основные CRUD-контракты, валидацию, фильтр дат и изоляцию владельцев. Добавленные инструменты дают воспроизводимый локальный контроль качества без изменения рабочего окружения. Новый CI проверен в отдельной ветке по разрешению пользователя; основная ветка и рабочие данные сохранены.')
completion(R7);R7.sources(7);R7.save()

R8=Report(8,'Проектирование и вёрстка мобильного и веб-приложения')
R8.p('Реализованы два клиента одного календаря: адаптивное веб-приложение и нативное Android-приложение. В работе описаны существующие экраны и интеграция с API; дополнительно проверены адаптивность, доступность, качество HTML и мобильные показатели страницы входа.')
R8.h('1 Цель и подход к реализации')
R8.p('Цель — завершить клиентские интерфейсы и их связь с сервером, обеспечить работу на разных разрешениях, обработку состояний и проверку качества. Вариант мобильного клиента — Kotlin/Jetpack Compose, прямо допустимый пунктом 4 задания. Веб использует Next.js, React и Tailwind: переписывать готовый проект на другую библиотеку оснований нет [1], с. 3–6.')
provenance(R8)
R8.table(['Раздел задания','Вариант проекта','Статус проверки'],[
 ('Сервер и данные','FastAPI + SQLAlchemy + PostgreSQL, JWT, Pydantic','63 backend-теста'),
 ('Адаптивная вёрстка','Grid/Flex, Tailwind, viewport, safe-area, fluid h1','Снимки 320/375/768/1440/1920'),
 ('Мобильный клиент','Нативные экраны Compose, системный выбор даты/времени','Существующая сборка 2.1; историческая проверка Poco'),
 ('Вывод/фильтр/формы','Календарь по датам, заметки, категории, аккаунт, аналитика','38 основных UI-сценариев на трёх профилях'),
 ('Интеграция с API','Общие контракты; загрузка, ошибки, обновление токенов','Сетевые и UI-тесты'),
 ('MCP и чат','/agent/mcp, /agent/chat, предпросмотр и подтверждение','Официальный MCP Inspector: чтение БД, предпросмотр, подтверждение; без реальной LLM'),
 ('Доступность и HTML','labels, focus trap, контраст, клавиатура, SVG/ico','axe на 3 экранах; Nu: 0 ошибок'),
 ('CI и качество','Действующие workflow + лабораторный labs79.yml','Ветка без деплоя; реальные красный и зелёный прогоны'),
 ],[1.5,2.9,2.3])
R8.h('2 Архитектура клиентской части')
R8.p('В вебе App Router разделяет /auth, /dashboard, /notes, /analytics, /agent и /account. DashboardPage управляет выбранной датой, режимом календаря и записями. MonthView и WeekView отвечают за отображение; EventForm — за ввод; Header и MobileNavigation — за переходы. api.ts централизует HTTP, преобразование snake_case/camelCase и обработку сессии. Дата передаётся как YYYY-MM-DD, время — как местное HH:MM; это предотвращает смещение календарного дня при преобразовании часовых поясов.')
R8.p('На Android PlannerModel хранит страницу, выбранный день, записи и черновик. CalendarScreens отображает календарь, карточки и редактор; CalendarApi выполняет запросы и обновляет токены; ReminderScheduler занимается локальными напоминаниями. Операции запускаются через coroutine, состояние busy защищает от повторного сохранения. Нативный интерфейс не является WebView-копией сайта.')
R8.image(NAV,'Основные разделы веб- и мобильного клиентов и сценарий перехода к созданию события.')
R8.h('3 Основные пользовательские сценарии')
R8.table(['Сценарий','Веб','Android'],[
 ('Создание события','Форма: название, категория, описание, дата, необязательное время','Нативный редактор и системные диалоги даты/времени'),
 ('Короткая заметка','Одно название; описание необязательно; пустая запись запрещена','Те же правила в Entry.validate и API'),
 ('Категория','Поиск со списком, своя категория и выбор из 64 цветов','Выпадающий выбор и палитра в редакторе'),
 ('Уведомления','Колокольчик, непрочитанные записи, отметка прочтения','Отдельный колокольчик и экран Inbox'),
 ('Навигация','В мобильном режиме меню слева и нижняя панель','Меню слева от логотипа; нижняя навигация'),
 ('Ошибки сети','Сообщение и повтор безопасного чтения; сохранённый ввод','Ошибка и возможность обновления/отмены ожидания'),
 ],[1.35,2.8,2.55])
R8.p('Для календаря выбран фильтр по дате и диапазону, а не каталог товаров, корзина или искусственная пагинация. Пользовательские записи являются основными сущностями предметной области. Индикаторы загрузки, пустые списки и ошибки сервера проверяются отдельно: UI08, UI19, UI31 и UI32.')
R8.h('4 Адаптивность и графика')
R8.p('Mobile-first-основа задаётся Tailwind-классами без префикса, изменения для широких экранов — sm/md/lg. Grid используется для календаря и карточек, Flexbox — для шапки и панелей. На ширине 320 px сняты боковые отступы узкой календарной сетки, чтобы даты сохраняли область касания не меньше 44×44 px без горизонтальной прокрутки. Для остальных элементов используются существующие минимальные размеры и safe-area-inset. Проверка SHOT01 измеряет размеры кнопок дат и ширину документа, а не только делает снимок.')
R8.p('Иконки интерфейса выполнены в SVG и масштабируются без растровых артефактов. Добавлены icon.svg и favicon.ico в зелёной палитре приложения; Android launcher-ресурсы уже существуют. У проекта нет контентной фотогалереи, поэтому искусственные picture/srcset не добавлялись ради демонстрации технологии. Веб не объявляется PWA: service worker и offline-кеширование не реализованы; в условии PWA-требования являются условными.')
R8.image(ART/'chromium-desktop-1440.png','Реальный снимок локальной веб-версии, Chromium, 1440×1000. Искусственный тестовый пользователь.')
R8.image(ART/'chromium-desktop-375.png','Та же локальная сборка при ширине 375 px. Меню находится слева, навигация доступна снизу.',width=3.0)
R8.table(['Браузер/профиль','Разрешения и результат','Доказательство'],[
 ('Chrome for Testing / Chromium','320, 375, 768, 1440, 1920 px; без горизонтального скролла','chromium-desktop-*.png; SHOT01'),
 ('Firefox','Те же пять ширин; сценарии и axe проходят','firefox-desktop-*.png'),
 ('Microsoft Edge','Те же пять ширин; axe и проверка размеров проходят','edge-desktop-*.png'),
 ('Мобильный профиль Chromium','375×812; touch/mobile-эмуляция','chromium-mobile, отдельный проект Playwright'),
 ],[1.6,3.0,2.1])
R8.p('Профиль iPhone в Chromium является эмуляцией viewport/touch, а не проверкой iOS/Safari. На Firefox проверялось изменение размера окна, а не эмуляция сенсорного устройства. Поэтому кроссбраузерный вывод ограничен перечисленными средами.')
R8.h('5 Нативное приложение и подтверждённые ограничения')
R8.p('Нативная версия 2.1 (5) сохраняет demo package и схему обновления прежнего APK. В текущей задаче не менялись Android-исходники и не выполнялась установка на личный телефон. Для иллюстрации работающего нативного календаря используется сохранённый снимок физического Poco от 1 декабря; он демонстрирует более ранний интерфейс и не выдаётся за свежий снимок версии 2.1.')
R8.image(ROOT/'output/stabilization-2026-12-01/poco-calendar.png','Исторический снимок реального Android-приложения на Poco, 01.12.2026. Расположение меню и набор экранов относятся к той версии.',width=2.65)
R8.p('Системные напоминания зависят от разрешения уведомлений, ограничений Android и режима энергосбережения. Полноценная offline-работа с синхронизацией не реализована: сетевые операции показывают ошибку и позволяют повторить действие. Для этой лабораторной offline-режим не вводился как обязательное новое требование.')
R8.h('6 Интеграция, MCP и управление изменениями')
R8.p('Клиенты получают и изменяют данные через один FastAPI API. JWT принадлежит конкретному пользователю; server-side фильтр владельца обязателен независимо от интерфейса. После сохранения клиент отображает ответ сервера, после удаления убирает запись. Во время загрузки показывается индикатор, при пустом списке — пояснение, при ошибке — доступное сообщение и повтор.')
R8.p('Раздел «Ассистент» реализует чат и импорт расписания. MCP-подобный stateless JSON-RPC endpoint поддерживает initialize, ping, tools/list и tools/call; инструменты читают записи текущего пользователя и готовят предложения. Изменения подтверждаются отдельно, имеют срок действия и не применяются повторно. Проверки test_mcp_calendar используют тестовую БД и подмену LLM. Официальный Inspector проверил initialize, tools/list, чтение реального события из QA PostgreSQL и propose_change. Предпросмотр не создаёт заметку; отдельное подтверждение сохраняет одну запись, повторное отклоняется. Полная сертификация MCP и смысловое качество реальной LLM не заявляются. Уже работающий вариант сохранён, экспериментальная часть не представлена как обязательная зависимость календаря.')
R8.h('7 Доступность и качество вёрстки')
R8.table(['Проверка','Фактический результат','Ограничение'],[
 ('Связь label/input','Исправлены редактор события и заметки; REG01 проходит','Наличие label — часть доступности, не полный аудит'),
 ('Клавиатура','Фокус удерживается в диалоге; Escape закрывает; фокус возвращается','REG02; отдельный hook useDialogFocus'),
 ('Контраст','Белая надпись на primary-кнопке: прежние 2,53:1 устранены','axe проверяет выбранные экраны, не все комбинации цвета'),
 ('axe WCAG AA','0 нарушений на auth/dashboard/notes в проверенных профилях','Автоматическая проверка не заменяет тест со скринридером'),
 ('Nu Html Checker','0 ошибок, 103 информационных сообщения в статическом экспорте','Info относится к JSX-записи пустых HTML-элементов'),
 ('Lighthouse mobile, /auth','Локальный замер 6 декабря: 100 / 100 / 96','Свежие показатели CI 9 декабря приведены в дополнении; это одна страница, не среднее по сайту'),
 ],[1.5,2.8,2.4])
R8.p('Добавлены :focus-visible, общие цветовые переменные, clamp() для заголовков и prefers-reduced-motion. Собственная страница not-found устраняет ошибки, найденные валидатором в стандартном Next.js error page: повторный title и встроенные style-правила. Функции календаря и схема данных при этих изменениях не менялись.')
R8.h('8 Макеты, инструменты ИИ и личный вклад')
R8.link('Редактируемые макеты Smart Calendar в Figma','https://www.figma.com/design/nk6Zqgnwwp14yTl4cHTtp8')
R8.p('Макеты использованы как исходный дизайн основных состояний, а не как полная спецификация каждого текущего поля. Реальный клиент адаптирован под короткие заметки, категории и уведомления. Основной исполнитель — Шибитов Николай; в git соответствующие изменения подписаны Nikolay (e071191, 327f7e0, d23a5a9). Другие участники или распределение несуществующих задач не добавлялись.')
R8.p('ИИ-ассистент использовался при анализе условий, создании POM/тестовых сценариев и черновиков отчётов. Проверка результата выполнялась компиляцией, реальными прогонами, анализом негативных результатов и рендерингом документов. История уточнений находится в qa/labs79/prompt-log.md: исходное ограничение «только локально», обнаруженные дефекты, корректировка тестовых селекторов и итоговый проверенный код. Реальные пароли и токены не требовались.')
R8.h('9 Вывод')
R8.p('Существующие веб- и Android-реализации покрывают основные сценарии предметной области и используют общий API. Адаптивность веб-клиента и выбранные критерии доступности подтверждены автоматическими проверками и снимками. Итерация улучшает качество без деплоя и изменения рабочей БД. CI опубликован только в лабораторной ветке. Непроверенные сценарии — реальная LLM, новый прогон на телефоне и полный ручной аудит WCAG — отделены от полученных результатов.')
completion(R8);R8.sources(8);R8.save()

R9=Report(9,'Автоматизированное тестирование веб-приложения')
R9.p('Для «Умного Календаря» создан отдельный локальный набор автоматизированных проверок. Итоговый прогон Playwright: 149 успешных выполнений, 0 падений, 0 пропусков, 0 flaky по классификации отчёта. В набор входят 38 основных UI-сценариев, три регрессии, визуальное сравнение, проверки доступности/разрешений и 15 HTTP API-тестов. Отчёт содержит тест-план, трассируемость, дефекты и реальные метрики.')
R9.h('1 Объект, риски и границы тестирования')
provenance(R9)
R9.p('Объект — локальная статическая сборка веб-клиента и отдельный FastAPI/PostgreSQL контур. Критичные риски: потеря или повторное создание записи, неверная дата, доступ к чужим данным, потеря сессии при временном сбое, недоступная клавиатурная форма и ошибки узкой вёрстки. Автоматизируются CRUD, валидация, сетевые состояния, навигация, семантика, сравнение снимков и короткая нагрузка. Не автоматизируются субъективная понятность интерфейса, реальные письма, push на физическом телефоне и смысловое качество LLM-ответов.')
R9.table(['Критерий входа','Критерий выхода'],[
 ('Собирается статический QA export, API healthy, миграции выполнены на временной БД','Нет падений итогового набора, сохранены HTML/JSON/JUnit и подтверждения исправлений'),
 ('Тестовые учётные записи генерируются отдельно; рабочие токены не используются','Критичные модули ≥60%; нет необработанных medium/high Bandit'),
 ('Установлены фиксируемые lock-файлом зависимости и браузеры','Есть доказательства негативных сценариев и документированные ограничения'),
 ],[3.35,3.35])
R9.h('2 Выбор инструментов и пирамида тестирования')
R9.p('Выбран Playwright Test: он объединяет управление несколькими браузерами, локаторы по роли, автоожидания, сетевые запросы, снимки, trace и HTML-отчёт. Это соответствует разрешённому инструментарию ЛР9 [1], с. 5–8. Selenium/Allure не добавлялись параллельно, поскольку второй UI-стек усложнил бы поддержку без дополнительного требования. Существующий unittest backend сохранён; новые HTTP-сценарии написаны на Playwright request.')
R9.image(PYRAMID,'Пирамида наборов проекта: больше дешёвых проверок логики и контрактов, меньше дорогих браузерных сценариев.')
R9.p('Нижний уровень — правила и HTTP-клиент: интервалы, запрет пустой заметки, политика паролей, обработка refresh. Интеграционный уровень проверяет ORM, миграции, владельцев и коды ответа. На UI оставлены действия пользователя, сообщения, навигация, состояние фокуса и адаптивность: их нельзя доказать только ответом API. Подготовка пользователя и части записей через API ускоряет UI-прогон; постусловия сохранения дополнительно читаются через API.')
R9.h('3 Изоляция среды и управление данными')
R9.table(['Часть','Реализация'],[
 ('Docker Compose','Имя calendar-labs79; собственная сеть; postgres:16-alpine, API отдельного образа.'),
 ('Данные','PostgreSQL в tmpfs, отдельная база coverage79 для полного backend-прогона. Удаление QA-контейнеров удаляет искусственные данные.'),
 ('Сайт','Статический export на 127.0.0.1:18030; API на 127.0.0.1:18080. На рабочих портах нагрузка не запускалась.'),
 ('Защита от ошибочного адреса','playwright.config.cjs допускает только QA loopback-порты; route fixture блокирует внешние origin.'),
 ('HTTPS-заглушка','Сборка указывает https://qa.invalid. Playwright перехватывает этот origin и направляет запрос только в QA API; наружу запрос не отправляется.'),
 ('Аккаунт и сессия','UUID-логин на каждый тест; установка токенов один раз на контекст. После logout сессия не восстанавливается.'),
 ('Параллельность','3 worker локально, 2 в CI. Нет зависимости от порядка тестов; уникальный владелец ограничивает записи.'),
 ],[1.5,5.2])
R9.p('Время ожидания задаётся QA_TIMEOUT, адреса — QA_WEB_URL/QA_API_URL; профиль CI задаётся CI=1. В тестах нет sleep/waitForTimeout: используются locator assertions, ожидание видимости и контролируемый Promise для состояния загрузки. Локально retries=0, в подготовленном CI retries=1; повтор не считается исправлением причины нестабильности.')
R9.h('4 Page Object Model и структура файлов')
R9.table(['Путь','Ответственность'],[
 ('pages/index.cjs','AuthPage, CalendarPage, EventDialog, NotesPage: локаторы, действия, чтение состояния; без expect/assert.'),
 ('tests/fixtures.cjs','Отдельный пользователь, сессия и безопасная маршрутизация только в QA.'),
 ('tests/ui.spec.cjs','38 основных UI-сценариев, включая четыре попарные комбинации формы.'),
 ('tests/api.spec.cjs','15 сетевых API-сценариев с позитивными и негативными исходами.'),
 ('tests/regression.spec.cjs','REG01–REG03: label, фокус диалога, контраст формы входа.'),
 ('tests/visual.spec.cjs','Сравнение auth со снимком на той же ОС и браузере; допуск 0,5% пикселей.'),
 ('tests/audit.spec.cjs','axe WCAG AA; снимки 320–1920; отсутствие overflow и размер дат ≥44×44.'),
 ('load/, scripts/, README.md','k6, Lighthouse, сборка отчётов и инструкции локального запуска.'),
 ],[2.1,4.6])
R9.p('Методы Page Objects возвращают текущий объект или объект следующей страницы: EventDialog.save() возвращает CalendarPage. Assertions размещены в сценариях, а не в POM. Используются ARIA-роли, связанные label и устойчивые placeholder; DOM-классы приложения не служат основным способом поиска элементов. CSS-селекторы применяются там, где проверяется сама геометрия сетки или конкретный native input.')
R9.h('5 Тест-кейсы и трассируемость требований')
R9.p('Условие «не менее 20 тест-кейсов» выполнено отдельным реестром ниже. Общие предусловия: свежий браузерный контекст, отдельный пользователь в QA, чистый список этого пользователя. Исключения для анонимных сценариев указаны в строке. В каждом случае шаги выполняются через UI, если явно не указан подготовительный API-запрос.')
CASES=[
 ('UI01','Состояния','Без сессии открыть /dashboard','Переход на /auth','Сессия'),
 ('UI02','Негативный','Отправить пустую форму входа','Сообщение «Заполните все поля»','Валидация'),
 ('UI03','Классы','Войти с существующим логином и неверным паролем','Ошибка; календарь закрыт','Сессия'),
 ('UI04','Классы','Войти с отсутствующим логином','Ошибка без входа','Сессия'),
 ('UI05','Позитивный','Зарегистрировать новый уникальный логин','Открыт календарь','Регистрация'),
 ('UI06','Позитивный','Войти с валидной парой','Открыт календарь','Вход'),
 ('UI07','Состояния','Открыть меню при необходимости и выйти','Токены очищены; /auth','Выход'),
 ('UI08','Пустое состояние','Открыть календарь нового пользователя','Пояснение об отсутствии записей','Вывод'),
 ('UI09','Позитивный','Создать событие с названием и датой','Карточка видна','CRUD'),
 ('UI10','Граница','Указать начало 09:00, оставить конец пустым','Сохранено; end_time=null','Интервал'),
 ('UI11','Классы','Создать интервал 09:00–10:00','Диалог закрыт, запись сохранена','Интервал'),
 ('UI12','Негативный','Указать начало 10:00, конец 09:00','Ошибка, диалог остаётся','Интервал'),
 ('UI13','Граница','Сохранить событие с пустым названием','Ошибка названия','Валидация'),
 ('UI14','Состояния','Подготовить событие API; изменить название UI','Новое название отображается','CRUD'),
 ('UI15','Состояния','Удалить подготовленное событие, подтвердить','Пустой список','CRUD'),
 ('UI16','Фильтр','Подготовить запись 2030-01-02; открыть сегодня','Будущая запись не показана','Дата'),
 ('UI17','Классы','В редакторе выбрать «Учёба»','Выбранная категория видна','Категории'),
 ('UI18','Позитивный','Создать свою категорию «Дом»','Есть в форме и ответе API','Категории'),
 ('UI19','Пустое состояние','Открыть заметки нового пользователя','Показан пустой список','Вывод'),
 ('UI20','Граница','Создать заметку только «Убраться»','Название отображается','Заметки'),
 ('UI21','Классы','Ввести только описание «Купить хлеб»','Текст становится заголовком','Заметки'),
 ('UI22','Состояния','Подготовить заметку API; изменить UI','Новое название видимо','CRUD'),
 ('UI23','Состояния','Удалить заметку, подтвердить','Пустой список','CRUD'),
 ('UI24','Граница','Название и описание — только пробелы','Кнопка сохранения disabled','Валидация'),
 ('UI25','Матрица','Открыть меню на mobile или ссылки desktop','Нужная навигация видима','Адаптивность'),
 ('UI26','Переход','Открыть /analytics','Показатель общего числа событий','Аналитика'),
 ('UI27','Переход','Открыть /account','Профиль доступен владельцу','Аккаунт'),
 ('UI28','Состояния','Заполнить событие и нажать «Отмена»','API-список остаётся пустым','CRUD'),
 ('UI29','Регрессия UI','Открыть редактор','Подпись ровно «Конец»','Вёрстка'),
 ('UI30','Граница','Открыть создание категории','В палитре 64 кнопки','Категории'),
 ('UI31','Ошибка сервера','Подменить только /notes на 503','Сообщение об ошибке и повтор','Сеть'),
 ('UI32','Загрузка','Удержать ответ /notes управляемым Promise','Виден индикатор загрузки','Сеть'),
 ('UI33','Права','API создаёт запись другому владельцу; открыть свой UI','Чужая запись не видна','Изоляция'),
 ('UI34','Геометрия','Открыть календарь в профиле проекта','scrollWidth ≤ innerWidth','Адаптивность'),
 ]
R9.table(['ID / техника','Шаги и данные','Ожидаемый результат'],[(a+'\n'+b,c,d) for a,b,c,d,e in CASES],[1.15,3.35,2.2])
R9.p('UI35A–D дополняют реестр попарным покрытием трёх бинарных факторов: название заполнено/пусто, начало задано/пусто, описание заполнено/пусто. Четыре строки покрывают все 12 сочетаний значений для трёх пар факторов. Положительные строки сохраняются; отрицательные показывают ошибку названия. Это ограниченное pairwise-покрытие формы, а не доказательство перебора всех бизнес-параметров.')
R9.table(['Случай','Название','Начало','Описание','Результат'],[
 ('UI35A','заполнено','пусто','пусто','успех'),('UI35B','заполнено','09:00','заполнено','успех'),('UI35C','пусто','пусто','заполнено','ошибка названия'),('UI35D','пусто','09:00','пусто','ошибка названия'),
 ],[.75,1.35,1.15,1.55,1.9])
R9.table(['Требование / user story','Кейсы','Автотест / уровень'],[
 ('R1 Вход, выход, защита маршрутов','UI01–07','ui.spec; API01–02; backend auth/MFA'),
 ('R2 События и интервалы','UI09–16, UI28, UI35A–D','ui.spec; API03–06, API11–13'),
 ('R3 Короткие заметки','UI19–24','ui.spec; API07–08; test_category_features'),
 ('R4 Категории и цвет','UI17–18, UI30','ui.spec; API09–10'),
 ('R5 Права владельца','UI33','ui.spec; API13; test_auth_and_isolation'),
 ('R6 Пусто/загрузка/ошибка','UI08, UI19, UI31–32','ui.spec; существующие api.test.cjs'),
 ('R7 Адаптивность и клавиатура','UI25, UI34, REG01–02','audit.spec SHOT01; regression.spec'),
 ('R8 Контраст, HTML, снимки','REG03, A11Y01, VIS01','axe; Nu; Lighthouse; screenshot compare'),
 ('R9 MCP-протокол и бизнес-сервисы','API14–15','api.spec; test_mcp_calendar'),
 ('R10 Покрытие и нагрузка','Coverage, LOAD01','coverage.py; k6 load/events.js'),
 ],[2.2,1.8,2.7])
R9.p('Матрица описывает выбранные 10 групп требований, не все возможные сценарии продукта. По этим группам есть автоматизированное покрытие; формальный процент полного покрытия технического задания не вычисляется. Пагинация и роли администратора не существуют в продукте и не создавались искусственно. Для чужого объекта контракт возвращает 404; 403 не подставляется в результаты.')
R9.h('6 API-тестирование и тестовые контракты')
R9.p('API01–15 выполняют настоящие сетевые запросы в отдельный API: анонимный отказ 401; профиль 200 и проверка отсутствия password_hash; событие 201 и схема; 422 для пустого названия; фильтр дат; удаление 204 и повторное 404; заметка без описания; запрет пустой записи; справочник и недопустимый цвет; дубликат 409; начало без окончания; неверный интервал; изоляция чужой записи; JSON-RPC unknown method; некорректный JSON 400. Проверки схемы — контрактные assertions типов и обязательных полей, а не заявление о проверке полного JSON Schema каждого ответа.')
R9.p('Важное уточнение тестового инструмента: строка в Playwright request с application/json может сериализоваться как корректный JSON-строковый литерал. Для настоящего parse error API15 передаёт Buffer.from("{invalid"). Изначальная ошибка ожидания -32700 вместо -32600 была ошибкой тестовой фикстуры, а не новым дефектом продукта; после уточнения итоговый сценарий проходит.')
R9.h('7 Три подтверждённых дефекта и регрессия')
R9.table(['Дефект','Шаги, ожидание и фактический результат до правки','Исправление и проверка'],[
 ('DEF-01\nMedium / P1','Windows, Chromium, редактор события. Найти поле по label «Название *». Ожидалось одно поле; найдено 0: у label отсутствовала связь с input.','Добавлены id/htmlFor; REG01: fail → pass. Также связаны поля заметок.'),
 ('DEF-02\nMedium / P1','Открыть редактор, сфокусировать последнюю кнопку, нажать Tab. Ожидался фокус в диалоге; document.activeElement вышел наружу.','useDialogFocus: Tab/Shift+Tab, Escape, возврат к opener; REG02: fail → pass.'),
 ('DEF-03\nMedium / P1','Открыть форму входа и запустить axe color-contrast. Белая надпись на #10b981: 2,53:1 вместо ≥4,5:1; у переключателя тоже нехватка контраста.','Primary #047857, более тёмный muted-текст; REG03: fail → pass.'),
 ],[1.0,3.35,2.35])
R9.p('Окружение дефектов: локальный QA export, Windows, Chromium desktop 1440×900. Подтверждения сохранены в tmp/labs-7-9/baseline: PNG, trace и HTML/JSON исходного красного прогона. Успешный повтор тех же REG01–03 — tmp/labs-7-9/regression-green. Итоговый общий отчёт снова подтверждает их прохождение во всех трёх основных проектах браузера. Артефакты с JWT тестового контура не следует публиковать без проверки.')
R9.p('Дополнительно исправлены доступные названия кнопок дат (видимое число должно входить в имя), контраст ссылок создания, узкие тач-области календаря и стандартная HTML-страница 404. Эти исправления подтверждены A11Y01, SHOT01 и Nu. К исходным трём дефектам не приписываются новые выдуманные ошибки ради количества.')
R9.h('8 Фактические результаты и покрытие')
duration=S['playwright']['duration']/1000
R9.table(['Набор / метрика','Результат','Контекст'],[
 ('Playwright','149 passed; 0 failed; 0 skipped; 0 flaky',f'Один итоговый прогон, {duration:.2f} с; retries=0'),
 ('Основные UI-сценарии','38 логических сценариев × 3 профиля','Chromium desktop, Firefox desktop, Chromium mobile'),
 ('Дополнительные браузерные проверки','Регрессии, visual, axe, размеры; отдельный Edge audit','В сумме 134 browser-выполнения; HTTP API — ещё 15'),
 ('Backend','63 passed, 22,691 с','Изолированная PostgreSQL, отдельная временная coverage79_*'),
 ('Frontend API unit','Существующий набор 18 тестов','Сетевые ошибки, сессии, гонки refresh'),
 ('Android JVM','Существующий набор 6 тестов','Правила дат/интервалов и восстановления'),
 ('Покрытие критичных Python-модулей','428 / 447 строк = 95,75%','Не покрытие всего frontend или всего репозитория'),
 ('Bandit','0 medium/high; 3 low','Контекстный анализ приведён ниже'),
 ('HTML / Lighthouse','Nu: 0 ошибок; local auth 6 декабря: 100 / 100 / 96','Свежий CI: дополнение от 9 декабря; Performance / Accessibility / Best Practices'),
 ],[1.75,2.5,2.45])
R9.table(['Критичный модуль','Покрыто / всего','Покрытие'],[(name,f"{x['covered_lines']} / {x['num_statements']}",f"{x['percent_covered']:.2f}%") for name,x in S['critical_modules'].items()],[3.1,1.8,1.8])
R9.p('Bandit low-находки: B105 в auth.py — строка запрещённого default key, который код отклоняет при запуске; B404/B603 в reset_mail.py — импорт и фиксированный subprocess для почты. Они не объявлены доказанными эксплуатируемыми уязвимостями и не удалены из отчёта. Порог medium/high пройден. Coverage — измерение исполняемых строк пяти выбранных модулей, не branch coverage и не оценка качества каждого утверждения.')
R9.h('9 Нагрузка, визуальная регрессия и нестабильность')
k=S['k6'];R9.table(['Параметр k6','Фактическое значение'],[
 ('Сценарий','3 виртуальных пользователя, 10 секунд, GET /api/events с токеном тестового владельца'),
 ('Запросы',f"{k['http_reqs']['count']} HTTP-запросов, включая регистрацию в setup; {k['http_reqs']['count']-1} итераций чтения"),
 ('Ошибки и checks','http_req_failed = 0%; checks = 100%'),
 ('Задержка',f"p95 = {k['http_req_duration']['p(95)']:.2f} мс; средняя = {k['http_req_duration']['avg']:.2f} мс"),
 ('Пороги','Ошибки <1%, p95 <500 мс, checks=100%; все выполнены'),
 ],[1.5,5.2])
R9.p('Тест выполнялся только в сети calendar-labs79_default. Он проверяет кратковременную работоспособность пустого списка при малой нагрузке; по нему нельзя утверждать максимальную производительность, масштабируемость или SLA публичного сервиса. Внешний Funnel и рабочая БД в измерение не входят.')
R9.p('VIS01 сравнивает форму входа с ранее проверенным снимком той же ОС/версии браузера. Первое сохранение эталона и последующее сравнение — разные действия; итоговый зелёный прогон выполнен без --update-snapshots. Анимации отключены, данные формы фиксированы. Скриншоты диапазона разрешений — отдельные доказательства и не считаются автоматически одобренными эталонами.')
R9.p('Причины промежуточных технических падений проанализированы: глобальный role=alert захватывал служебный Next route-announcer; точное имя кнопки не учитывало знак «+»; ошибочная сериализация JSON меняла ожидаемый код. Исправления — сужение локатора до формы/контейнера, корректное семантическое имя и Buffer для сырых байтов. Фиксированные задержки и произвольное увеличение timeout не применялись. Отсутствие flaky в одном итоговом прогоне не доказывает отсутствие нестабильности на длительной серии.')
R9.h('10 CI и воспроизведение на защите')
R9.p('Конвейер labs79.yml опубликован только в codex/labs79-completion. Браузеры Chromium/Firefox и мобильный профиль выполняются внутри официального Linux-контейнера Playwright; API/PostgreSQL находятся в отдельной сети. Linux-эталоны сначала созданы явным --update-snapshots, просмотрены, затем проверены обычным сравнением. Windows-эталоны сохранены отдельно. Порог покрытия и статический анализ проверяются перед упаковкой; при ошибке workflow возвращает ненулевой код и сохраняет HTML/JUnit, снимки, видео и trace.')
R9.p('Первый CI f7be1f4 проверяет три настоящих дефекта исходной версии d23a5a9: REG01–03 падают на трёх профилях, всего 9 отказов. После исправлений выполнен полный набор. Ссылки на красный и окончательный зелёный прогоны приведены в дополнении; это реальные GitHub Actions, а не переименованные локальные отчёты.')
R9.link('Успешный CI базовой версии 2.1',PROJECT+'/actions/runs/47674208386')
R9.p('Для защиты: выполнить подготовку по qa/labs79/README.md; npm test — полный headless-прогон; npx playwright test --headed --project=chromium-desktop --grep UI20 — один видимый сценарий; npm run test:ui — интерактивный выбор; npm run report — HTML-отчёт. Проверить создание короткой заметки и отрицательный интервал, затем показать summary.json, coverage HTML и baseline REG01–03. Остановить только QA: docker compose -f qa/labs79/compose.yml down.')
R9.h('11 Документация применения ИИ')
R9.p('Исходные ограничения пользователя: «Самое главное чтобы выполнение лабы не навредило исходному проекту, поэтому пока всё делаем локально и аккуратно» и «если у нас уже есть реализация ... оставь и опиши конкретно наш вариант работы». Эти указания определили отдельный QA-каталог и временную БД. Затем пользователь разрешил публикацию только лабораторной ветки и CI без деплоя. ИИ сгенерировал первоначальные POM, сценарии, часть фикстур и черновик отчётов; ответственность за принятый код и объяснение на защите остаётся у автора.')
R9.table(['Итерация','Анализ результата','Уточнение и проверенный итог'],[
 ('1. Анализ методичек и кода','Уже есть backend/Android/CI; отсутствует единый POM/HTML/coverage/k6-набор','Сохранён стек; новый qa/labs79 не меняет зависимости frontend.'),
 ('2. Генерация REG01–03','Проверки выявили реальные label/focus/contrast дефекты','Сохранён красный прогон; исправления подтверждены теми же тестами.'),
 ('3. Уточнение UI-локаторов','Next announcer и «+» вызывали ошибки самого теста','Локаторы сужены до формы, точные имена исправлены.'),
 ('4. JSON и API parse error','Строка была сериализована как JSON-значение','Использован Buffer; 400 и -32700 проверены реально.'),
 ('5. Общая верификация','149 выполнений, coverage, axe, Nu, Lighthouse и k6','Числа берутся из JSON-артефактов; отчёты отрендерены и просмотрены.'),
 ],[1.4,2.7,2.6])
R9.p('Полный журнал условий и уточнений — qa/labs79/prompt-log.md; финальный проверенный код — pages/, tests/, frontend/src/hooks/useDialogFocus.ts и изменения форм/CSS. Данные генерировались для учебных пользователей, production-секреты в промпты и артефакты отчётов не включались. AI полезен для шаблонов и проверки полноты, но способен ошибаться в селекторах, сериализации и интерпретации метрик; поэтому генерация не является доказательством выполнения.')
R9.h('12 Сводная модель проекта для итогового отчёта')
R9.p('Постановка задачи: помочь пользователю планировать личные события и короткие дела на компьютере и телефоне. Основные действия — вход, выбор дня, создание/изменение записи, заметки, уведомления и просмотр загруженности. Стратегия дизайна: календарь как главный рабочий экран, спокойная зелёная палитра, цвет категории как дополнительный признак, mobile-first-сетки, короткий путь создания и видимая обратная связь. Подробности ранних лабораторных остаются в docs/lab4_task1–5.md и docs/lab5_report.md; ниже приведены актуализированные схемы по текущему коду, а не перепечатка устаревших проектных полей.')
R9.image(BUSINESS,'Диаграмма бизнес-процесса планирования. Условия успешного сохранения совпадают с текущими правилами API.')
R9.image(USECASE,'Диаграмма вариантов использования. Роль — авторизованный владелец; административные роли в продукт не добавлялись.')
R9.image(ACTIVITY,'Диаграмма деятельности с ветвлением по результату проверки формы и прав.')
R9.image(CLASSES,'Диаграмма классов/модулей клиента и их зависимостей. CalendarEvent — TypeScript-модель; Android использует Entry.')
R9.image(OBJECTS,'Диаграмма объектов с искусственными значениями. Это иллюстрация структуры, не извлечение из рабочей базы.')
R9.image(COMP,'Диаграмма компонентов: веб, Android, API, сервисы и БД; LLM вынесена в необязательный блок.')
R9.image(DEPLOY,'Диаграмма развёртывания. Опубликованная версия показана как существующая; новая QA-итерация изолирована локально.')
R9.image(ERD,'ERD доменных таблиц и предложений агента. Дополнительные FK пользователей перечислены в тексте ЛР7; категории событий — снимки без FK.')
R9.image(SECURITY,'Служебные таблицы дополняют ERD до 12 ORM-моделей. reset_rates и mail_slots не имеют FK на users.')
R9.p('Логотип и иконки уже применяются в проекте; в этой итерации добавлены SVG/ICO веб-иконки. Презентации проекта сохранены отдельно, например output/coursework_defense_2026-12-06/final/Шибитов_Умный_календарь_14_слайдов.pptx. Новая презентация и повторная защита не проводились: пользователь запросил три отчёта и локальные доработки. При подготовке защиты следует добавить слайд с текущими метриками тестирования.')
R9.h('13 Вывод о готовности и оставшиеся действия')
R9.p('Закрыты недостающие воспроизводимые проверки: браузеры Docker, принятые Linux-эталоны, официальный MCP Inspector, удалённый CI с настоящим red/green и порядок тестов/lint перед упаковкой Android. Основные сценарии проходят, три дефекта защищены регрессиями, покрытие выше порога, автоматические проверки качества и нагрузочный smoke успешны. Деплой приложения не выполнялся. Защита с живой демонстрацией остаётся действием автора; новая проверка на физическом телефоне, пользовательские исследования ЛР6, полный ручной WCAG-аудит, предельная нагрузка и смысловое качество реальной LLM не подменяются этими автотестами.')
completion(R9);R9.sources(9);R9.save()

# Native Markdown evidence registers remain useful without opening Word.
plan = ['# Тест-план и матрица ЛР7–9','',
        'Объект: локальная сборка поверх d23a5a9, QA API и временная PostgreSQL. Никаких запросов с тестовыми данными в production.',
        'Критерии: 0 итоговых падений, критичные модули >=60%, Bandit medium/high=0, k6 errors<1% и p95<500ms.',
        'Ограничения: не измеряются SUS/понятность, реальные письма, физические push, предел нагрузки и качество LLM.',
        '', '| ID | Техника | Действия | Ожидание | Требование |','|---|---|---|---|---|']
plan += ['| '+' | '.join(row)+' |' for row in CASES]
plan += ['', 'UI35A–D: pairwise трёх бинарных факторов, таблица комбинаций находится в отчёте ЛР9.',
         'Автотесты: ui.spec.cjs для UI01–UI35; api.spec.cjs для API01–API15; regression.spec.cjs для DEF-01–03.',
         'Итоговые метрики: artifacts/summary.json. Красный и зелёный CI: evidence/completion-2026-12-09.json; публикация только в отдельной ветке без деплоя.']
(ROOT/'qa/labs79/test-plan.md').write_text('\n'.join(plan),encoding='utf-8')

print('Created reports:')
for p in sorted(OUT.glob('*.docx')): print(p.relative_to(ROOT))
