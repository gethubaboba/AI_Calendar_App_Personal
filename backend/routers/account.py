"""Account settings, password changes, verified email and reminder schedule."""
import base64
import hashlib
import hmac
import io
import secrets
from dataclasses import replace
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Request
from pydantic import BaseModel, EmailStr, Field
from sqlalchemy import func
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

import models
import schemas
from auth import SECRET_KEY, get_current_user, get_locked_user, hash_password, issue_tokens
from db import get_session, SessionLocal
from services import mfa, password_reset, reset_mail

router = APIRouter(prefix="/api/account", tags=["account"])


class ProfilePatch(BaseModel):
    name: schemas.Name | None = None
    username: schemas.Username | None = None
    password: str | None = None
    code: str | None = None
    theme: str | None = None
    timezone: str | None = None
    reminders_enabled: bool | None = None
    reminder_minutes: int | None = Field(default=None, ge=0, le=10080)


class Sensitive(BaseModel):
    password: str = Field(min_length=1, max_length=1024)
    code: str = Field(default="", max_length=128)


class ChangePassword(Sensitive):
    new_password: schemas.NewPassword


class BindEmail(Sensitive):
    email: EmailStr


class ConfirmEmail(BaseModel):
    code: str = Field(pattern=r"^[0-9]{8}$")


def sensitive(db, user, data):
    mfa.require_password(db, user, data.password)
    if user.mfa_enabled:
        mfa.accept_factor(db, user, data.code)


@router.patch("", response_model=schemas.UserOut)
def update_profile(data: ProfilePatch, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    changes = data.model_dump(exclude_unset=True, exclude={"password", "code"})
    if any(v is None for v in changes.values()):
        raise HTTPException(422, "Настройки не могут быть null")
    if "theme" in changes and changes["theme"] not in ("light", "dark", "system"):
        raise HTTPException(422, "Выберите светлую, тёмную или системную тему")
    if "timezone" in changes:
        try:
            ZoneInfo(changes["timezone"])
        except (ZoneInfoNotFoundError, ValueError):
            raise HTTPException(422, "Неизвестный часовой пояс") from None
    if "username" in changes and changes["username"] != user.username:
        if not data.password:
            raise HTTPException(422, "Для изменения логина подтвердите пароль")
        sensitive(db, user, Sensitive(password=data.password or "", code=data.code or ""))
    for key, value in changes.items():
        setattr(user, key, value)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(409, "Логин уже занят") from None
    db.refresh(user)
    return user


@router.post("/password", response_model=schemas.Token)
def change_password(data: ChangePassword, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    sensitive(db, user, data)
    user.password_hash = hash_password(data.new_password)
    user.auth_version += 1
    user.mfa_pending_secret = None
    user.mfa_pending_expires_at = None
    db.query(models.PasswordResetToken).filter_by(user_id=user.id).delete(synchronize_session=False)
    db.query(models.EmailVerification).filter_by(user_id=user.id).delete(synchronize_session=False)
    db.query(models.MFAChallenge).filter_by(user_id=user.id).delete(synchronize_session=False)
    tokens = issue_tokens(user, mfa=user.mfa_enabled)
    db.commit()
    return tokens


def verification_digest(uid, email, code):
    return hmac.new(SECRET_KEY.encode(), f"email:{uid}:{email}:{code}".encode(), hashlib.sha256).hexdigest()


def deliver_verification(config, email, code, slot_id, owner):
    try:
        reset_mail.send_reset_mail(config, email, code)
    finally:
        with SessionLocal() as db:
            db.query(models.PasswordResetMailSlot).filter_by(id=slot_id, owner=owner).update(
                {"owner": None, "lease_until": password_reset.utcnow()}, synchronize_session=False)
            db.commit()


@router.post("/email/request", response_model=schemas.AuthMessage)
def request_email(data: BindEmail, background: BackgroundTasks, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    config = replace(reset_mail.configuration(), purpose="verify")
    sensitive(db, user, data)
    email = str(data.email).lower()
    if db.query(models.User).filter(func.lower(models.User.email) == email, models.User.id != user.id).first():
        raise HTTPException(409, "Эта почта уже связана с другим аккаунтом")
    uid, version = user.id, user.auth_version
    delivery = password_reset.reserve_delivery(db, email)
    if not delivery:
        raise HTTPException(429, "Письмо уже запрошено. Повторите позже.", headers={"Retry-After": "60"})
    user = db.query(models.User).filter_by(id=uid).with_for_update().populate_existing().one()
    if user.auth_version != version:
        raise HTTPException(401, "Сессия изменена. Войдите заново.")
    old = db.query(models.EmailVerification).filter_by(user_id=uid).first()
    attempts = old.attempts if old and old.expires_at > password_reset.utcnow() else 0
    if attempts >= 5:
        raise HTTPException(429, "Слишком много неверных кодов. Повторите через 20 минут.")
    if old:
        db.delete(old)
        db.flush()
    code = f"{secrets.randbelow(100000000):08d}"
    now = password_reset.utcnow()
    db.add(models.EmailVerification(token_hash=verification_digest(uid, email, code), user_id=uid,
        email=email, auth_version=version, expires_at=now + timedelta(minutes=20), requested_at=now, attempts=attempts))
    db.commit()
    background.add_task(deliver_verification, config, email, code, *delivery)
    return {"message": "Код подтверждения запрошен. Проверьте почту и спам. Если письмо не пришло, повторите запрос позже."}


@router.post("/email/confirm", response_model=schemas.Token)
def confirm_email(data: ConfirmEmail, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    pending = db.query(models.EmailVerification).filter_by(user_id=user.id).with_for_update().first()
    if (pending is None or pending.auth_version != user.auth_version or pending.expires_at <= password_reset.utcnow()):
        raise HTTPException(400, "Код истёк. Запросите письмо заново.")
    if pending.attempts >= 5:
        raise HTTPException(429, "Превышено число попыток")
    if not hmac.compare_digest(pending.token_hash, verification_digest(user.id, pending.email, data.code)):
        pending.attempts += 1
        db.commit()
        raise HTTPException(400, "Неверный код подтверждения")
    if db.query(models.User).filter(func.lower(models.User.email) == pending.email, models.User.id != user.id).first():
        raise HTTPException(409, "Почта уже занята")
    user.email, user.email_verified, user.legacy_email_login = pending.email, True, False
    user.auth_version += 1
    db.delete(pending)
    db.query(models.PasswordResetToken).filter_by(user_id=user.id).delete(synchronize_session=False)
    db.query(models.MFAChallenge).filter_by(user_id=user.id).delete(synchronize_session=False)
    tokens = issue_tokens(user, mfa=user.mfa_enabled)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(409, "Почта уже занята") from None
    return tokens


@router.put("/avatar", response_model=schemas.UserOut)
async def upload_avatar(request: Request, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    from PIL import Image, ImageOps, UnidentifiedImageError
    raw = bytearray()
    async for chunk in request.stream():
        raw.extend(chunk)
        if len(raw) > 262144:
            raise HTTPException(413, "Изображение должно быть не больше 256 КиБ")
    try:
        with Image.open(io.BytesIO(raw)) as source:
            if source.format not in ("PNG", "JPEG", "WEBP") or source.width * source.height > 4000000:
                raise ValueError()
            image = ImageOps.exif_transpose(source)
            image.thumbnail((256, 256))
            image = image.convert("RGB")
            out = io.BytesIO()
            image.save(out, format="JPEG", quality=85)
    except (UnidentifiedImageError, OSError, ValueError, Image.DecompressionBombError):
        raise HTTPException(422, "Выберите PNG, JPEG или WebP до 4 мегапикселей") from None
    user.avatar_url = "data:image/jpeg;base64," + base64.b64encode(out.getvalue()).decode()
    db.commit()
    db.refresh(user)
    return user


@router.delete("/avatar", response_model=schemas.UserOut)
def delete_avatar(user=Depends(get_locked_user), db: Session = Depends(get_session)):
    user.avatar_url = None
    db.commit()
    return user


@router.get("/reminders")
def reminders(user=Depends(get_current_user), db: Session = Depends(get_session)):
    if not user.reminders_enabled:
        return []
    zone = ZoneInfo(user.timezone)
    now = datetime.now(timezone.utc)
    today = now.astimezone(zone).date()
    rows = []
    for cls, kind, clock in ((models.Event, "event", "start_time"), (models.Note, "note", "time")):
        items = db.query(cls).filter(cls.user_id == user.id, cls.date >= today,
                                    cls.date <= today + timedelta(days=366)).all()
        for item in items:
            at = getattr(item, clock)
            if at is None:
                continue
            scheduled = datetime.combine(item.date, at, zone).astimezone(timezone.utc)
            trigger = scheduled - timedelta(minutes=user.reminder_minutes)
            if trigger > now:
                rows.append({"key": f"{kind}:{item.id}", "title": item.title,
                    "trigger_at": int(trigger.timestamp() * 1000), "occurs_at": scheduled.isoformat()})
    return sorted(rows, key=lambda row: row["trigger_at"])[:1000]
