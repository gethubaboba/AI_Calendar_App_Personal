# Локальный тестовый контур ЛР7–9

Стек: Playwright Test, POM, axe-core, Lighthouse, Nu Html Checker, coverage.py, Bandit, k6. Зависимости изолированы от `frontend/package.json`.

Контур `calendar-labs79` использует только `127.0.0.1:18030` (статический сайт), `127.0.0.1:18080` (API) и временную PostgreSQL в tmpfs. Здесь нет пользовательских записей и production-секретов. Не подставлять рабочий сервер: конфигурация отклоняет другие адреса. Браузер блокирует внешние запросы и перенаправляет фиктивный origin `https://qa.invalid` только в тестовый API.

## Подготовка в PowerShell

Готовый безопасный вариант сборки статики из корня: `./qa/labs79/scripts/build-site.ps1`. Он создаёт папку site и восстанавливает прежние значения переменных окружения после сборки. Ниже приведены те же шаги вручную.

Из корня проекта:

```powershell
docker compose -f qa/labs79/compose.yml up -d --build --wait
cd frontend
$env:PAGES_BUILD='1'
$env:NEXT_PUBLIC_API_URL='https://qa.invalid'
npm ci  # только при отсутствии установленных зависимостей
npx next build --webpack
Copy-Item out/* ../qa/labs79/site -Recurse -Force
cd ../qa/labs79
npm ci
npx playwright install chromium firefox
```

Перед `Copy-Item` создать папку `qa/labs79/site`, если она отсутствует. `PAGES_BUILD` и `NEXT_PUBLIC_API_URL` задаются только в терминале тестового запуска; `.env.local` приложения не меняется. На Windows используется Webpack из-за воспроизводимой ошибки Turbopack при запуске CSS-процесса.

## Запуск

```powershell
npm test                                      # headless, Chromium + Firefox, desktop + mobile
npx playwright test --project=firefox-desktop  # один браузер
npx playwright test --grep UI20               # один сценарий
npx playwright test --headed --project=chromium-desktop
npm run test:ui                               # интерактивный выбор тестов
$env:QA_EDGE='1'; npm test                     # дополнительно Edge, если установлен
npm run report
```

`QA_WEB_URL` и `QA_API_URL` позволяют выбрать localhost вместо 127.0.0.1 на тех же портах. `QA_TIMEOUT` — предел теста в миллисекундах (по умолчанию 30000); CI включает один повтор и два worker. На локальном итоговом прогоне повторов нет. Для профиля CI установить `CI=1`.

HTML: `artifacts/html/index.html`; JSON: `artifacts/results.json`; JUnit XML: `artifacts/junit.xml`. При ошибке сохраняются PNG, видео и trace; открыть: `npx playwright show-trace <путь-к-trace.zip>`. Артефакты содержат только искусственные тестовые учётные записи, но JWT в trace всё равно следует считать чувствительными: не публиковать трассировки без проверки, срок хранения CI — 7 дней.

POM-классы в `pages/` выполняют действия и читают локаторы; assertions находятся в `tests/`. Каждому тесту создаётся отдельный пользователь через API, поэтому порядок запуска не влияет на данные. Сессия устанавливается один раз на контекст, после выхода не восстанавливается. Удаление временного окружения удаляет все тестовые записи: `docker compose -f qa/labs79/compose.yml down` из корня. Рабочие `planner_*` контейнеры не затрагиваются.

## Снимки, доступность и качество

Сначала вручную проверить снимки и только затем принять новую базу: `npx playwright test tests/visual.spec.cjs --update-snapshots`. Обычный прогон сравнивает с сохранённой базой. Базы зависят от ОС; текущие относятся к Windows. Linux CI не подменяет их и исключает VIS01 до создания отдельно проверенной Linux-базы. Диапазон 320–1920 проверяется отдельным SHOT01; это не визуальные эталоны.

Lighthouse: запустить `node scripts/serve.cjs`, затем в другом терминале `node scripts/lighthouse.mjs`. Проверяется мобильная страница входа; показатели не распространяются автоматически на закрытые страницы.

HTML: `java -jar node_modules/vnu-jar/build/dist/vnu.jar --skip-non-html --format json --stdout site`. Это локальная реализация Nu Html Checker, используемого сервисом W3C, без отправки страниц наружу.

Coverage/Bandit: отдельный `Dockerfile.python`, который строится после `calendar-labs79-api:local`. Порог 60% установлен для `routers/events.py`, `routers/notes.py`, `services/agent_changes.py`, `schemas.py`, `password_policy.py`; не для всего проекта. Три low-находки Bandit анализируются в отчёте; medium/high в текущем коде нет.

Нагрузка: `load/events.js`, 3 VU, 10 секунд, только `http://api:8000` в сети `calendar-labs79_default`; контейнер grafana/k6 запускается с примонтированными `/scripts` и `/artifacts`. Пороги: ошибки <1%, p95 <500 мс, успешность checks=100%. Это smoke, а не определение предела нагрузки.

Готовые команды из корня: `./qa/labs79/scripts/check-html.ps1`, `./qa/labs79/scripts/run-python-checks.ps1`, `./qa/labs79/scripts/run-load.ps1`. Python-проверки создают отдельную случайно именованную БД внутри QA-контейнера, используют её только для тестов и удаляют именно эту базу после окончания. Bandit сохраняет все находки и отдельно отклоняет medium/high. Повторный запуск перезапишет соответствующие результаты в artifacts; итоговые материалы текущего прогона сохранены в архиве отчётов.

Новый workflow `.github/workflows/labs79.yml` подготовлен локально. Он не опубликован и не запускался в GitHub в этой итерации. Существующие workflow проекта и онлайн-версия сохранены. Отрицательные и успешные результаты новых регрессионных тестов приложены как локальные отчёты.
