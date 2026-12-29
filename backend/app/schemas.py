"""Request and response shapes. FastAPI rejects anything that does not match."""
from datetime import date, datetime
from typing import Annotated, Literal
from zoneinfo import available_timezones

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator

Title = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=200)]
Email = Annotated[
    str,
    StringConstraints(
        strip_whitespace=True, to_lower=True, max_length=254,
        pattern=r"^[^@\s]+@[^@\s]+\.[^@\s]+$",
    ),
]
Priority = Annotated[int, Field(ge=1, le=3)]
Minutes = Annotated[int, Field(ge=5, le=480)]
Status = Literal["pending", "in_progress", "completed", "cancelled"]
GoalStatus = Literal["active", "paused", "completed"]


class Strict(BaseModel):
    model_config = ConfigDict(extra="forbid")


class Out(BaseModel):
    model_config = ConfigDict(from_attributes=True)


class Register(Strict):
    name: Title
    email: Email
    password: str = Field(min_length=8, max_length=128)


class Login(Strict):
    email: Email
    password: str = Field(max_length=128)


class Token(BaseModel):
    access_token: str
    token_type: str = "bearer"


class UserOut(Out):
    id: int
    name: str
    email: str
    daily_available_minutes: int
    timezone: str


class Preferences(Strict):
    daily_available_minutes: int = Field(ge=15, le=960)
    timezone: str

    @field_validator("timezone")
    @classmethod
    def known_timezone(cls, value: str) -> str:
        if value not in available_timezones():
            raise ValueError("Unknown timezone")
        return value


class TaskIn(Strict):
    title: Title
    description: str = Field("", max_length=2000)
    priority: Priority = 2
    estimated_minutes: Minutes = 30
    due_date: date | None = None
    goal_id: int | None = None


class TaskUpdate(Strict):
    title: Title | None = None
    description: str | None = Field(None, max_length=2000)
    priority: Priority | None = None
    estimated_minutes: Minutes | None = None
    due_date: date | None = None
    status: Status | None = None

    @field_validator("title", "description", "priority", "estimated_minutes", "status")
    @classmethod
    def not_null(cls, value):
        if value is None:
            raise ValueError("This field cannot be null")
        return value


class TaskOut(Out):
    id: int
    goal_id: int | None
    title: str
    description: str
    priority: int
    status: str
    estimated_minutes: int
    due_date: date | None
    scheduled_date: date | None
    depends_on: list[int]
    completed_at: datetime | None
    overdue: bool = False


class GoalIn(Strict):
    title: Title
    description: str = Field("", max_length=2000)
    deadline: date | None = None
    status: GoalStatus = "active"


class GoalOut(Out):
    id: int
    title: str
    description: str
    deadline: date | None
    status: str
    progress_percent: int = 0


class GoalText(Strict):
    text: str = Field(min_length=5, max_length=2000)


class GoalAnalysis(BaseModel):
    title: Title
    deadline: date | None = None
    daily_available_minutes: int | None = Field(None, ge=15, le=960)
    questions: list[str] = Field(default_factory=list, max_length=5)


class PlanRequest(Strict):
    title: Title
    description: str = Field("", max_length=2000)
    deadline: date
    daily_available_minutes: int = Field(ge=15, le=960)


class PlanTask(BaseModel):
    title: Title
    description: str = Field("", max_length=2000)
    milestone: str = Field("", max_length=200)
    priority: Priority = 2
    estimated_minutes: Minutes
    # Positions (starting at 0) of earlier tasks in this list.
    depends_on: list[int] = Field(default_factory=list)


class Plan(BaseModel):
    tasks: list[PlanTask] = Field(min_length=1, max_length=60)

    @field_validator("tasks")
    @classmethod
    def only_earlier_dependencies(cls, tasks):
        for index, task in enumerate(tasks):
            if any(d < 0 or d >= index for d in task.depends_on):
                raise ValueError("A task may only depend on an earlier task")
        return tasks


class PlanProposal(PlanRequest):
    """What the user reviews, edits and sends back to approve."""

    tasks: list[PlanTask]
    dates: list[date | None] = Field(default_factory=list)
    warnings: list[str] = Field(default_factory=list)


class PlanApproval(PlanRequest):
    tasks: list[PlanTask] = Field(min_length=1, max_length=60)


class ScheduleOut(Out):
    id: int
    status: str
    items: list[dict]
    unscheduled: list[dict]


class ChatIn(Strict):
    message: str = Field(min_length=1, max_length=2000)


class PendingAction(BaseModel):
    id: int
    description: str


class ChatOut(BaseModel):
    reply: str
    pending_action: PendingAction | None = None


class Confirmation(Strict):
    action_id: int
    approve: bool
