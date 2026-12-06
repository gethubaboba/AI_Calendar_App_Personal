"""
schemas.py — Pydantic-схемы для валидации запросов и формирования ответов API.
"""

# Импортируем типы под алиасами, чтобы имена полей (date, time) не конфликтовали
# с именами типов в Pydantic v2 при разрешении аннотаций.
import datetime as _dt
from typing import Optional, List, Literal, Annotated
from pydantic import BaseModel, EmailStr, Field, StringConstraints, AfterValidator, BeforeValidator, model_validator, AliasChoices
from password_policy import validate_password

def reject_nul(value):
    if isinstance(value, str) and "\x00" in value:
        raise ValueError("Текст содержит недопустимый символ")
    return value


Title = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=512), BeforeValidator(reject_nul)]
Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=255), BeforeValidator(reject_nul)]
Link = Annotated[str, StringConstraints(strip_whitespace=True, max_length=512), BeforeValidator(reject_nul)]
Text = Annotated[str, StringConstraints(max_length=100000), BeforeValidator(reject_nul)]
NewPassword = Annotated[str, AfterValidator(validate_password)]
Username = Annotated[str, StringConstraints(min_length=3, max_length=64, pattern=r"^[a-z0-9_][a-z0-9_.-]*$"), BeforeValidator(lambda v: v.strip().lower() if isinstance(v, str) else v)]


class PartialUpdate(BaseModel):
    @model_validator(mode="after")
    def reject_required_null(self):
        for field in self.model_fields_set & {"title", "name", "text", "date", "type"}:
            if getattr(self, field) is None:
                raise ValueError(f"Поле {field} не может быть null")
        return self


# Удобные псевдонимы
Date     = _dt.date
Time     = _dt.time
DateTime = _dt.datetime


# ─────────────────────────────────────────────
# USER
# ─────────────────────────────────────────────

class UserCreate(BaseModel):
    username: Optional[Username] = None
    email: Optional[EmailStr] = None
    name: Optional[Name] = None
    password: NewPassword

    @model_validator(mode="after")
    def identity(self):
        if not self.username and not self.email:
            raise ValueError("Укажите логин")
        if not self.name:
            self.name = self.username or str(self.email).split("@")[0]
        return self


class UserLogin(BaseModel):
    identifier: str = Field(min_length=1, max_length=255, validation_alias=AliasChoices("identifier", "username", "email"))
    password: str


class UserOut(BaseModel):
    id: int
    username: str
    email: Optional[EmailStr] = None
    email_verified: bool
    name: str
    avatar_url: Optional[str] = None
    created_at: DateTime
    theme: Literal["light", "dark", "system"]
    timezone: str
    reminders_enabled: bool
    reminder_minutes: int

    model_config = {"from_attributes": True}


class UserUpdate(PartialUpdate):
    name: Optional[Name] = None
    avatar_url: Optional[Link] = None


# ─────────────────────────────────────────────
# AUTH TOKENS
# ─────────────────────────────────────────────

class Token(BaseModel):
    access_token: str
    refresh_token: str
    token_type: str = "bearer"
    recovery_token: Optional[str] = None


class TokenRefresh(BaseModel):
    refresh_token: str


class MFARequired(BaseModel):
    mfa_required: Literal[True] = True
    challenge_token: str


class MFACode(BaseModel):
    code: str = Field(min_length=1, max_length=128)


class MFAVerify(MFACode):
    challenge_token: str = Field(min_length=1, max_length=128)


class MFASetup(BaseModel):
    password: str = Field(min_length=1, max_length=1024)


class MFADisable(MFASetup, MFACode):
    pass


class MFAEnabled(Token):
    recovery_codes: List[str]


class PasswordForgot(BaseModel):
    email: EmailStr


class PasswordReset(BaseModel):
    token: str = Field(min_length=1, max_length=128)
    new_password: NewPassword


class AuthMessage(BaseModel):
    message: str


# ─────────────────────────────────────────────
# EVENT
# ─────────────────────────────────────────────

EventType = Literal["meeting", "task", "note"]


class CategoryCreate(BaseModel):
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80), BeforeValidator(reject_nul)]
    color: str

    @model_validator(mode="after")
    def palette_color(self):
        from category_palette import COLORS
        self.color = self.color.lower()
        if self.color not in COLORS:
            raise ValueError("Выберите один из 64 цветов")
        return self


class EventCreate(BaseModel):
    title: Title
    description: Optional[Text] = None
    date: Date
    start_time: Optional[Time] = None
    end_time: Optional[Time] = None
    type: EventType = "task"
    link: Optional[Link] = None
    category_name: Optional[str] = Field(default=None, max_length=80)
    category_color: Optional[str] = None
    template_id: Optional[int] = None


class EventUpdate(PartialUpdate):
    category_name: Optional[str] = Field(default=None, max_length=80)
    category_color: Optional[str] = None
    title: Optional[Title] = None
    description: Optional[Text] = None
    date: Optional[Date] = None
    start_time: Optional[Time] = None
    end_time: Optional[Time] = None
    type: Optional[EventType] = None
    link: Optional[Link] = None


class EventOut(BaseModel):
    id: int
    user_id: int
    title: str
    description: Optional[str] = None
    date: Date
    start_time: Optional[Time] = None
    end_time: Optional[Time] = None
    type: str
    link: Optional[str] = None
    category_name: Optional[str] = Field(default=None, max_length=80)
    category_color: Optional[str] = None
    template_id: Optional[int] = None
    created_at: DateTime

    model_config = {"from_attributes": True}


# ─────────────────────────────────────────────
# NOTE
# ─────────────────────────────────────────────

class NoteCreate(BaseModel):
    title: Title = "Без названия"
    text: Text = ""
    note_date: Optional[str] = None   # строка "YYYY-MM-DD", конвертируется в роутере
    time: Optional[Time] = None


class NoteUpdate(PartialUpdate):
    title: Optional[Title] = None
    text: Optional[Text] = None
    note_date: Optional[str] = None   # строка "YYYY-MM-DD", конвертируется в роутере
    time: Optional[Time] = None


class NoteOut(BaseModel):
    id: int
    user_id: int
    title: str
    text: str
    date: Optional[Date] = None
    time: Optional[Time] = None
    created_at: DateTime

    model_config = {"from_attributes": True}


# ─────────────────────────────────────────────
# EVENT TEMPLATE
# ─────────────────────────────────────────────

class TemplateCreate(BaseModel):
    title: Title
    type: EventType = "task"
    default_duration: Optional[int] = Field(default=None, ge=1, le=1440)
    description: Optional[Text] = None
    link: Optional[Link] = None


class TemplateOut(BaseModel):
    id: int
    user_id: int
    title: str
    type: str
    default_duration: Optional[int] = None
    description: Optional[str] = None
    link: Optional[str] = None

    model_config = {"from_attributes": True}


# ─────────────────────────────────────────────
# NOTIFICATION
# ─────────────────────────────────────────────

class NotificationOut(BaseModel):
    id: int
    user_id: int
    event_id: int
    message: str
    is_read: bool
    send_at: DateTime
    sent: bool

    model_config = {"from_attributes": True}


# ─────────────────────────────────────────────
# ANALYTICS
# ─────────────────────────────────────────────

class EventTypeCount(BaseModel):
    type: str
    count: int


class DailyActivity(BaseModel):
    date: Date
    count: int


class AnalyticsOut(BaseModel):
    total_events: int
    by_type: List[EventTypeCount]
    daily_activity: List[DailyActivity]
    total_notes: int
