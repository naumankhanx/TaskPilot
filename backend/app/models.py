from datetime import date, datetime, timezone

from sqlalchemy import JSON, ForeignKey, String, Text
from sqlalchemy.orm import Mapped, mapped_column, relationship

from .core import Base


def now() -> datetime:
    return datetime.now(timezone.utc)


def owner() -> Mapped[int]:
    return mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)


class User(Base):
    __tablename__ = "users"
    id: Mapped[int] = mapped_column(primary_key=True)
    name: Mapped[str] = mapped_column(String(100))
    email: Mapped[str] = mapped_column(String(254), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    # Preferences live on the user in this version (one set per user).
    daily_available_minutes: Mapped[int] = mapped_column(default=120)
    timezone: Mapped[str] = mapped_column(String(64), default="Asia/Karachi")
    created_at: Mapped[datetime] = mapped_column(default=now)


class Goal(Base):
    __tablename__ = "goals"
    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = owner()
    title: Mapped[str] = mapped_column(String(200))
    description: Mapped[str] = mapped_column(Text, default="")
    deadline: Mapped[date | None]
    status: Mapped[str] = mapped_column(String(20), default="active")
    created_at: Mapped[datetime] = mapped_column(default=now)
    tasks: Mapped[list["Task"]] = relationship(cascade="all, delete-orphan")


class Task(Base):
    __tablename__ = "tasks"
    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = owner()
    goal_id: Mapped[int | None] = mapped_column(
        ForeignKey("goals.id", ondelete="CASCADE"), index=True
    )
    title: Mapped[str] = mapped_column(String(200))
    description: Mapped[str] = mapped_column(Text, default="")
    priority: Mapped[int] = mapped_column(default=2)  # 1 high, 2 medium, 3 low
    status: Mapped[str] = mapped_column(String(20), default="pending")
    estimated_minutes: Mapped[int] = mapped_column(default=30)
    due_date: Mapped[date | None]
    scheduled_date: Mapped[date | None]
    depends_on: Mapped[list[int]] = mapped_column(JSON, default=list)
    completed_at: Mapped[datetime | None]
    created_at: Mapped[datetime] = mapped_column(default=now)


class Schedule(Base):
    """A proposed timetable. Nothing changes until the user approves it."""

    __tablename__ = "schedules"
    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = owner()
    status: Mapped[str] = mapped_column(String(20), default="proposed")
    items: Mapped[list] = mapped_column(JSON)
    unscheduled: Mapped[list] = mapped_column(JSON)
    created_at: Mapped[datetime] = mapped_column(default=now)


class AgentExecution(Base):
    """Log of every tool call. Also holds actions waiting for confirmation."""

    __tablename__ = "agent_executions"
    id: Mapped[int] = mapped_column(primary_key=True)
    user_id: Mapped[int] = owner()
    tool_name: Mapped[str] = mapped_column(String(50))
    input_data: Mapped[dict] = mapped_column(JSON)
    output_data: Mapped[dict] = mapped_column(JSON, default=dict)
    status: Mapped[str] = mapped_column(String(20))
    created_at: Mapped[datetime] = mapped_column(default=now)
