from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session
from sqlalchemy.exc import IntegrityError
from db import get_session
from auth import get_current_user
import models, schemas
from category_palette import DEFAULT_CATEGORIES

router = APIRouter(prefix="/api/categories", tags=["categories"])

@router.get("")
def categories(user=Depends(get_current_user), db: Session=Depends(get_session)):
    return DEFAULT_CATEGORIES + [{"name": c.name, "color": c.color} for c in db.query(models.Category).filter_by(user_id=user.id).order_by(models.Category.id)]

@router.post("", status_code=201)
def create(data: schemas.CategoryCreate, user=Depends(get_current_user), db: Session=Depends(get_session)):
    names = [c["name"] for c in categories(user, db)]
    if data.name.casefold() in {n.casefold() for n in names}:
        raise HTTPException(409, "Категория с таким названием уже существует")
    db.add(models.Category(user_id=user.id, **data.model_dump()))
    try:
        db.commit()
    except IntegrityError:
        db.rollback()
        raise HTTPException(409, "Категория с таким названием уже существует")
    return data.model_dump()

def validate_category(name, color, user_id, db):
    if name is None and color is None:
        return
    choices = DEFAULT_CATEGORIES + [{"name": c.name, "color": c.color} for c in db.query(models.Category).filter_by(user_id=user_id)]
    if {"name": name, "color": color} not in choices:
        raise HTTPException(422, "Выберите существующую категорию")
