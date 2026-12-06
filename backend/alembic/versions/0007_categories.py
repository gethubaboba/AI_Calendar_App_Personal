"""User categories and event category snapshots."""
from alembic import op
import sqlalchemy as sa
revision = "0007"
down_revision = "0006"

def upgrade():
    op.create_table("categories", sa.Column("id", sa.Integer, primary_key=True),
        sa.Column("user_id", sa.Integer, sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False),
        sa.Column("name", sa.String(80), nullable=False), sa.Column("color", sa.String(7), nullable=False),
        sa.UniqueConstraint("user_id", "name", name="uq_categories_user_name"))
    op.add_column("events", sa.Column("category_name", sa.String(80)))
    op.add_column("events", sa.Column("category_color", sa.String(7)))
    op.execute("UPDATE notes SET title = substr(trim(text), 1, 512), text = CASE WHEN length(trim(text)) <= 512 THEN '' ELSE text END WHERE title = 'Без названия' AND length(trim(text)) > 0")

def downgrade():
    op.drop_column("events", "category_color")
    op.drop_column("events", "category_name")
    op.drop_table("categories")
