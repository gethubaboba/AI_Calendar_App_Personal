"""
routers/auth.py — эндпоинты аутентификации.

POST /api/auth/register  — регистрация нового пользователя
POST /api/auth/login     — вход, возвращает JWT-токены
POST /api/auth/refresh   — обновление access-токена по refresh-токену
GET  /api/auth/me        — информация о текущем пользователе
"""

from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, status
from sqlalchemy.orm import Session
from sqlalchemy import func, or_
from sqlalchemy.exc import IntegrityError
import secrets
from datetime import timedelta

from db import get_session
import models
import schemas
from auth import (
    hash_password,
    issue_tokens,
    session_user,
    get_current_user,
    get_locked_user,
)
from services import mfa, password_reset, reset_mail

router = APIRouter(prefix="/api/auth", tags=["auth"])


@router.post("/register", response_model=schemas.Token, status_code=status.HTTP_201_CREATED)
def register(data: schemas.UserCreate, db: Session = Depends(get_session)):
    """Регистрация нового пользователя по email и паролю."""
    username = data.username or "u_" + secrets.token_hex(8)
    existing = db.query(models.User).filter(or_(models.User.username == username,
        func.lower(models.User.email) == str(data.email).lower() if data.email else False)).first()
    if existing:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Логин или почта уже заняты",
        )
    user = models.User(
        username=username,
        email=str(data.email).lower() if data.email else None,
        name=data.name,
        password_hash=hash_password(data.password),
    )
    db.add(user)
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(409, "Логин или почта уже заняты") from None
    db.refresh(user)
    return issue_tokens(user)


@router.post("/login", response_model=schemas.Token | schemas.MFARequired)
def login(data: schemas.UserLogin, db: Session = Depends(get_session)):
    """Вход пользователя. Возвращает access + refresh токены."""
    identifier = data.identifier.strip().lower()
    if "@" in identifier:
        matches = db.query(models.User).filter(func.lower(models.User.email) == identifier,
            or_(models.User.email_verified.is_(True), models.User.legacy_email_login.is_(True))).with_for_update().limit(2).all()
        user = matches[0] if len(matches) == 1 else None
    else:
        user = db.query(models.User).filter(models.User.username == identifier).with_for_update().first()
    if not user or not user.password_hash:
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="Неверный логин, почта или пароль")
    mfa.require_password(db, user, data.password)
    if user.mfa_enabled:
        return mfa.new_challenge(db, user)
    tokens = issue_tokens(user)
    db.commit()
    return tokens


@router.post("/refresh", response_model=schemas.Token)
def refresh_token(data: schemas.TokenRefresh, db: Session = Depends(get_session)):
    """Обновление access-токена по refresh-токену."""
    user = session_user(data.refresh_token, db, expected_type="refresh", lock=True)
    return issue_tokens(user, mfa=user.mfa_enabled)


@router.post("/password/forgot", response_model=schemas.AuthMessage)
def forgot_password(data: schemas.PasswordForgot, background: BackgroundTasks,
                    db: Session = Depends(get_session)):
    config = reset_mail.configuration()
    email = str(data.email).strip().lower()
    delivery = password_reset.reserve_delivery(db, email)
    if delivery:
        background.add_task(password_reset.deliver_reset, email, config, *delivery)
    return {"message": password_reset.REQUEST_MESSAGE}


@router.post("/password/reset", response_model=schemas.AuthMessage)
def reset_password(data: schemas.PasswordReset, db: Session = Depends(get_session)):
    return password_reset.reset_password(db, data.token, data.new_password)


@router.post("/mfa/verify", response_model=schemas.Token)
def verify_mfa(data: schemas.MFAVerify, db: Session = Depends(get_session)):
    try:
        token_hash = mfa.digest(data.challenge_token)
    except UnicodeError:
        raise HTTPException(401, "Недействительный запрос входа") from None
    challenge = db.get(models.MFAChallenge, token_hash)
    if challenge is None:
        raise HTTPException(401, "Недействительный запрос входа")
    # Always lock user before challenge. Refresh the latter after waiting so two
    # requests holding an earlier snapshot cannot consume it twice.
    user = db.query(models.User).filter_by(id=challenge.user_id).with_for_update().populate_existing().first()
    challenge = (db.query(models.MFAChallenge).filter_by(token_hash=token_hash)
                 .with_for_update().populate_existing().first())
    if (user is None or challenge is None or not user.mfa_enabled
            or challenge.auth_version != user.auth_version
            or challenge.expires_at <= mfa.utcnow() or challenge.attempts >= mfa.MAX_FAILURES):
        raise HTTPException(401, "Запрос входа истёк. Введите пароль снова.")
    used_recovery = mfa.accept_factor(db, user, data.code, challenge)
    tokens = issue_tokens(user, mfa=True)
    if used_recovery:
        # A narrowly scoped, single-use proof lets a user who used their last
        # recovery code replace a lost factor. It never authenticates API calls.
        proof = secrets.token_urlsafe(32)
        db.add(models.MFAChallenge(token_hash=mfa.digest("disable:" + proof), user_id=user.id,
                                  auth_version=user.auth_version,
                                  expires_at=mfa.utcnow() + timedelta(seconds=300)))
        tokens.recovery_token = "recover-" + proof
    db.delete(challenge)
    db.commit()
    return tokens


@router.get("/mfa/status")
def mfa_status(user: models.User = Depends(get_current_user)):
    return {"enabled": user.mfa_enabled, "recovery_codes_remaining": len(user.mfa_recovery_hashes)}


@router.post("/mfa/setup")
def setup_mfa(data: schemas.MFASetup, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    return mfa.setup(db, user, data.password)


@router.post("/mfa/enable", response_model=schemas.MFAEnabled)
def enable_mfa(data: schemas.MFACode, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    return mfa.enable(db, user, data.code)


@router.post("/mfa/disable", response_model=schemas.Token)
def disable_mfa(data: schemas.MFADisable, user=Depends(get_locked_user), db: Session = Depends(get_session)):
    return mfa.disable(db, user, data.password, data.code)


@router.get("/me", response_model=schemas.UserOut)
def get_me(current_user: models.User = Depends(get_current_user)):
    """Возвращает профиль текущего аутентифицированного пользователя."""
    return current_user
