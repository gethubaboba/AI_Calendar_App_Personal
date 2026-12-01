"""Optional verified email, unique logins, preferences and timed notes."""
from alembic import op
import sqlalchemy as sa

revision = "0006"
down_revision = "0005"


def upgrade():
    op.add_column("users", sa.Column("username", sa.String(64), nullable=True))
    op.execute("UPDATE users SET username = 'user_' || id::text")
    op.alter_column("users", "username", nullable=False)
    op.create_unique_constraint("uq_users_username", "users", ["username"])
    op.alter_column("users", "email", existing_type=sa.String(255), nullable=True)
    op.alter_column("users", "avatar_url", existing_type=sa.String(512), type_=sa.Text())
    for column in (
        sa.Column("email_verified", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("legacy_email_login", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("theme", sa.String(16), nullable=False, server_default="system"),
        sa.Column("timezone", sa.String(64), nullable=False, server_default="Europe/Moscow"),
        sa.Column("reminders_enabled", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("reminder_minutes", sa.Integer, nullable=False, server_default="0"),
    ):
        op.add_column("users", column)
    # Keep existing email credentials usable without pretending they were verified.
    op.execute("UPDATE users SET legacy_email_login = true WHERE email IS NOT NULL")
    op.add_column("notes", sa.Column("time", sa.Time, nullable=True))
    op.create_table("email_verifications",
        sa.Column("token_hash", sa.String(64), primary_key=True),
        sa.Column("user_id", sa.Integer, sa.ForeignKey("users.id", ondelete="CASCADE"), nullable=False, unique=True),
        sa.Column("email", sa.String(255), nullable=False),
        sa.Column("auth_version", sa.Integer, nullable=False),
        sa.Column("expires_at", sa.DateTime, nullable=False),
        sa.Column("requested_at", sa.DateTime, nullable=False),
        sa.Column("attempts", sa.Integer, nullable=False, server_default="0"))


def downgrade():
    raise RuntimeError("Restore the pre-upgrade backup to downgrade: email-less accounts cannot fit the old schema")
