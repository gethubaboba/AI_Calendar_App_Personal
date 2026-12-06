"""Feature contracts on an isolated SQLite database; no live data is used."""
import unittest
from fastapi.testclient import TestClient
from sqlalchemy import create_engine
from sqlalchemy.orm import Session
from sqlalchemy.pool import StaticPool
from main import app
from db import Base, get_session
from auth import get_current_user
from models import User
from category_palette import COLORS

class CategoryFeaturesTest(unittest.TestCase):
    def setUp(self):
        engine = create_engine("sqlite://", connect_args={"check_same_thread": False}, poolclass=StaticPool)
        self.addCleanup(engine.dispose)
        Base.metadata.create_all(engine)
        self.db = Session(engine)
        self.addCleanup(self.db.close)
        self.user = User(name="QA", username="qa")
        self.other = User(name="Other", username="other")
        self.db.add_all([self.user, self.other]); self.db.commit()
        app.dependency_overrides[get_session] = lambda: self.db
        app.dependency_overrides[get_current_user] = lambda: self.user
        self.addCleanup(app.dependency_overrides.clear)
        self.client = TestClient(app)
        self.addCleanup(self.client.close)

    def call(self, method, path, status=200, **body):
        response = self.client.request(method, "/api/" + path, json=body or None)
        self.assertEqual(status, response.status_code, response.text)
        return response.json() if status != 204 else None

    def test_migration_preserves_content(self):
        import importlib.util
        from pathlib import Path
        from alembic.migration import MigrationContext
        from alembic.operations import Operations
        from sqlalchemy import text
        migration_path = Path(__file__).parent / "alembic/versions/0007_categories.py"
        spec = importlib.util.spec_from_file_location("categories_migration", migration_path)
        migration = importlib.util.module_from_spec(spec); spec.loader.exec_module(migration)
        engine = create_engine("sqlite://")
        try:
            with engine.begin() as connection:
                connection.execute(text("CREATE TABLE users (id INTEGER PRIMARY KEY)"))
                connection.execute(text("CREATE TABLE events (id INTEGER PRIMARY KEY)"))
                connection.execute(text("CREATE TABLE notes (id INTEGER PRIMARY KEY, title TEXT NOT NULL, text TEXT NOT NULL)"))
                for i, body in enumerate(["Убраться", "Длинная заметка " * 100]):
                    connection.execute(text("INSERT INTO notes VALUES (:id, 'Без названия', :body)"), {"id": i, "body": body})
                with Operations.context(MigrationContext.configure(connection)):
                    migration.upgrade()
                rows = connection.execute(text("SELECT title, text FROM notes ORDER BY id")).all()
                self.assertEqual(("Убраться", ""), tuple(rows[0]))
                self.assertEqual("Длинная заметка " * 100, rows[1][1])
                connection.execute(text("SELECT category_name, category_color FROM events"))
        finally:
            engine.dispose()

    def test_short_notes_and_empty_guard(self):
        note = self.call("POST", "notes", 201, title="Убраться")
        self.assertEqual("", note["text"])
        text_only = self.call("POST", "notes", 201, text="Купить хлеб")
        self.assertEqual("Купить хлеб", text_only["title"])
        self.assertEqual("", text_only["text"])
        self.call("POST", "notes", 422, text="   ")
        self.call("PUT", f"notes/{note['id']}", 422, title="Без названия", text="  ")
        self.assertEqual("Убраться", next(n for n in self.call("GET", "notes") if n["id"] == note["id"])["title"])

    def test_open_ended_events_and_updates(self):
        event = self.call("POST", "events", 201, title="Начало", date="2026-12-06", start_time="09:00")
        self.assertIsNone(event["end_time"])
        self.call("POST", "events", 422, title="Конец", date="2026-12-06", end_time="10:00")
        self.call("PUT", f"events/{event['id']}", 200, end_time="10:00")
        self.call("PUT", f"events/{event['id']}", 422, end_time="08:00")
        self.assertIsNone(self.call("PUT", f"events/{event['id']}", 200, end_time=None)["end_time"])

    def test_categories_palette_ownership_and_persistence(self):
        self.assertEqual(64, len(set(COLORS)))
        self.assertEqual("Задача", self.call("GET", "categories")[0]["name"])
        self.call("POST", "categories", 422, name="Плохой цвет", color="#ffffff")
        custom = self.call("POST", "categories", 201, name="  Дом  ", color=COLORS[12])
        self.call("POST", "categories", 409, name="дом", color=COLORS[0])
        self.assertIn(custom, self.call("GET", "categories"))
        event = self.call("POST", "events", 201, title="Уборка", date="2026-12-06", category_name=custom["name"], category_color=custom["color"])
        self.assertEqual(custom["name"], event["category_name"])
        app.dependency_overrides[get_current_user] = lambda: self.other
        self.assertNotIn(custom, self.call("GET", "categories"))
        self.call("POST", "events", 422, title="Чужая категория", date="2026-12-06", category_name=custom["name"], category_color=custom["color"])

if __name__ == "__main__":
    unittest.main()
