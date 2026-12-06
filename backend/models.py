"""
models.py — SQLAlchemy ORM-модели для PostgreSQL.

Таблицы:
  - users            : информация о пользователе
  - events           : события/задачи/встречи
  - notes            : заметки
  - event_templates  : шаблоны событий
  - notifications    : уведомления
"""

from datetime import datetime, date, time
from sqlalchemy import (
    Column, Integer, String, Boolean, DateTime, Date, Time,
    ForeignKey, Text, BigInteger, UniqueConstraint, func, text
)
from sqlalchemy.orm import relationship
from sqlalchemy import JSON
import secrets
from db import Base


class User(Base):
    """Пользователь системы."""
    __tablename__ = "users"

    id = Column(Integer, primary_key=True, index=True)
    username = Column(String(64), unique=True, nullable=False, default=lambda: "u_" + secrets.token_hex(8))
    email = Column(String(255), unique=True, nullable=True, index=True)
    email_verified = Column(Boolean, nullable=False, default=False, server_default=text("false"))
    legacy_email_login = Column(Boolean, nullable=False, default=False, server_default=text("false"))
    name = Column(String(255), nullable=False)
    password_hash = Column(String(255), nullable=True)   # None для OAuth-пользователей
    avatar_url = Column(Text, nullable=True)
    theme = Column(String(16), nullable=False, default="system", server_default="system")
    timezone = Column(String(64), nullable=False, default="Europe/Moscow", server_default="Europe/Moscow")
    reminders_enabled = Column(Boolean, nullable=False, default=False, server_default=text("false"))
    reminder_minutes = Column(Integer, nullable=False, default=0, server_default=text("0"))
    created_at = Column(DateTime, server_default=func.now(), nullable=False)

    auth_version = Column(Integer, nullable=False, default=0, server_default=text("0"))
    mfa_enabled = Column(Boolean, nullable=False, default=False, server_default=text("false"))
    mfa_secret = Column(Text, nullable=True)
    mfa_pending_secret = Column(Text, nullable=True)
    mfa_pending_expires_at = Column(DateTime, nullable=True)
    mfa_last_step = Column(BigInteger, nullable=True)
    mfa_recovery_hashes = Column(JSON, nullable=False, default=list, server_default=text("'[]'"))
    mfa_failures = Column(Integer, nullable=False, default=0, server_default=text("0"))
    mfa_locked_until = Column(DateTime, nullable=True)
    password_failures = Column(Integer, nullable=False, default=0, server_default=text("0"))
    password_locked_until = Column(DateTime, nullable=True)

    # Связи
    events = relationship("Event", back_populates="user", cascade="all, delete-orphan")
    notes = relationship("Note", back_populates="user", cascade="all, delete-orphan")
    templates = relationship("EventTemplate", back_populates="user", cascade="all, delete-orphan")
    notifications = relationship("Notification", back_populates="user", cascade="all, delete-orphan")


class MFAChallenge(Base):
    __tablename__ = "mfa_challenges"

    token_hash = Column(String(64), primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    auth_version = Column(Integer, nullable=False)
    expires_at = Column(DateTime, nullable=False, index=True)
    attempts = Column(Integer, nullable=False, default=0, server_default=text("0"))


class EmailVerification(Base):
    __tablename__ = "email_verifications"
    token_hash = Column(String(64), primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, unique=True)
    email = Column(String(255), nullable=False)
    auth_version = Column(Integer, nullable=False)
    expires_at = Column(DateTime, nullable=False)
    requested_at = Column(DateTime, nullable=False)
    attempts = Column(Integer, nullable=False, default=0, server_default=text("0"))


class PasswordResetToken(Base):
    __tablename__ = "password_reset_tokens"

    token_hash = Column(String(64), primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, unique=True)
    auth_version = Column(Integer, nullable=False)
    expires_at = Column(DateTime, nullable=False, index=True)


class PasswordResetRate(Base):
    __tablename__ = "password_reset_rates"

    key = Column(String(64), primary_key=True)
    window_start = Column(DateTime, nullable=False)
    count = Column(Integer, nullable=False, default=0, server_default=text("0"))
    last_request_at = Column(DateTime, nullable=False, index=True)


class PasswordResetMailSlot(Base):
    __tablename__ = "password_reset_mail_slots"

    id = Column(Integer, primary_key=True)
    owner = Column(String(64), nullable=True)
    lease_until = Column(DateTime, nullable=False)


class Event(Base):
    """Событие: встреча, задача или заметка-событие."""
    __tablename__ = "events"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    title = Column(String(512), nullable=False)
    description = Column(Text, nullable=True)
    date = Column(Date, nullable=False, index=True)
    start_time = Column(Time, nullable=True)
    end_time = Column(Time, nullable=True)
    type = Column(String(50), nullable=False, default="task")  # 'meeting' | 'task' | 'note'
    link = Column(String(512), nullable=True)
    template_id = Column(Integer, ForeignKey("event_templates.id", ondelete="SET NULL"), nullable=True)
    created_at = Column(DateTime, server_default=func.now(), nullable=False)

    category_name = Column(String(80), nullable=True)
    category_color = Column(String(7), nullable=True)

    # Связи
    user = relationship("User", back_populates="events")
    template = relationship("EventTemplate")
    notifications = relationship("Notification", back_populates="event", cascade="all, delete-orphan")


class Note(Base):
    """Текстовая заметка пользователя."""
    __tablename__ = "notes"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    title = Column(String(512), nullable=False, default="Без названия")
    text = Column(Text, nullable=False)
    date = Column(Date, nullable=True)   # привязка к конкретной дате (необязательно)
    time = Column(Time, nullable=True)
    created_at = Column(DateTime, server_default=func.now(), nullable=False)

    # Связи
    user = relationship("User", back_populates="notes")


class EventTemplate(Base):
    """Шаблон события для быстрого создания."""
    __tablename__ = "event_templates"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    title = Column(String(512), nullable=False)
    type = Column(String(50), nullable=False, default="task")  # 'meeting' | 'task' | 'note'
    default_duration = Column(Integer, nullable=True)   # длительность в минутах
    description = Column(Text, nullable=True)
    link = Column(String(512), nullable=True)

    # Связи
    user = relationship("User", back_populates="templates")


class AgentProposal(Base):
    __tablename__ = "agent_proposals"
    id = Column(String(64), primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    expires_at = Column(DateTime, nullable=False, index=True)
    changes = Column(JSON, nullable=False)


class Notification(Base):
    """Уведомление о предстоящем событии."""
    __tablename__ = "notifications"

    id = Column(Integer, primary_key=True, index=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False, index=True)
    event_id = Column(Integer, ForeignKey("events.id", ondelete="CASCADE"), nullable=False, index=True)
    message = Column(Text, nullable=False)
    is_read = Column(Boolean, default=False, nullable=False)
    send_at = Column(DateTime, nullable=False)    # когда отправить уведомление
    sent = Column(Boolean, default=False, nullable=False)

    # Связи
    user = relationship("User", back_populates="notifications")
    event = relationship("Event", back_populates="notifications")


class Category(Base):
    __tablename__ = "categories"
    __table_args__ = (UniqueConstraint("user_id", "name", name="uq_categories_user_name"),)
    id = Column(Integer, primary_key=True)
    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    name = Column(String(80), nullable=False)
    color = Column(String(7), nullable=False)
