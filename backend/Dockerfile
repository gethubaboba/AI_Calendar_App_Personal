# Dockerfile для FastAPI backend
FROM python:3.12-slim

# Рабочая директория внутри контейнера
WORKDIR /app

# Копируем зависимости и устанавливаем их
COPY requirements.txt requirements.lock ./
RUN pip install --no-cache-dir --upgrade pip && pip install --no-cache-dir -r requirements.txt -c requirements.lock

# Копируем исходный код
COPY . .

# Открываем порт API
EXPOSE 8000

# Запуск uvicorn (hot-reload для разработки)
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000", "--reload"]
