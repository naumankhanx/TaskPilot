"""Business rules shared by the API and the AI agent. No AI in this file."""
from datetime import date, timedelta

from fastapi import HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from . import models, schemas
from .core import today_for

OPEN = ("pending", "in_progress")
HORIZON_DAYS = 365


def owned(db: Session, model, item_id: int, user: models.User):
    """Fetch a row only if it belongs to this user. 404 hides other users' data."""
    item = db.get(model, item_id)
    if item is None or item.user_id != user.id:
        raise HTTPException(404, f"{model.__name__} not found")
    return item


def task_out(task: models.Task, today: date) -> schemas.TaskOut:
    out = schemas.TaskOut.model_validate(task)
    out.overdue = task.status in OPEN and task.due_date is not None and task.due_date < today
    return out


def list_tasks(db, user, status=None, search=None, overdue=False):
    query = select(models.Task).where(models.Task.user_id == user.id)
    if status:
        query = query.where(models.Task.status == status)
    if search:
        query = query.where(models.Task.title.icontains(search, autoescape=True))
    if overdue:
        query = query.where(models.Task.status.in_(OPEN), models.Task.due_date < today_for(user))
    query = query.order_by(
        models.Task.scheduled_date.is_(None), models.Task.scheduled_date,
        models.Task.due_date.is_(None), models.Task.due_date, models.Task.priority, models.Task.id
    )
    return list(db.scalars(query))

def create_task(db, user, data: schemas.TaskIn) -> models.Task:
    if data.goal_id is not None:
        owned(db, models.Goal, data.goal_id, user)
    task = models.Task(user_id=user.id, **data.model_dump())
    db.add(task)
    db.commit()
    return task


def update_task(db, user, task_id: int, data: schemas.TaskUpdate) -> models.Task:
    task = owned(db, models.Task, task_id, user)
    changes = data.model_dump(exclude_unset=True)
    if "status" in changes and changes["status"] != task.status:
        task.completed_at = models.now() if changes["status"] == "completed" else None
    for key, value in changes.items():
        setattr(task, key, value)
    db.commit()
    return task


def delete_task(db, user, task_id: int) -> None:
    task = owned(db, models.Task, task_id, user)
    others = db.scalars(select(models.Task).where(models.Task.user_id == user.id))
    for other in others:
        if task_id in other.depends_on:
            other.depends_on = [d for d in other.depends_on if d != task_id]
    db.delete(task)
    db.commit()


def schedule(tasks: list[dict], start: date, daily_minutes: int, break_minutes: int = 10,
             used: dict[date, int] | None = None):
    """Greedy day filler.

    tasks: dicts with id, minutes, priority, due (date or None), depends_on.
    Returns ({task_id: day}, {task_id: reason}).
    Order: earliest deadline first, then priority. A task is placed no earlier
    than the day of its prerequisites. Every extra task in a day costs a break.
    """
    used = dict(used or {})
    remaining = {t["id"]: t for t in tasks}
    placed: dict = {}
    failed: dict = {}

    while remaining:
        ready = [t for t in remaining.values()
                 if not any(d in remaining for d in t["depends_on"])]
        if not ready:
            failed.update({i: "Circular dependency" for i in remaining})
            break
        task = min(ready, key=lambda t: (t["due"] or date.max, t["priority"], t["id"]))
        del remaining[task["id"]]

        if any(d in failed for d in task["depends_on"]):
            failed[task["id"]] = "A task it depends on could not be scheduled"
            continue
        if task["minutes"] > daily_minutes:
            failed[task["id"]] = "Longer than your daily time; split it"
            continue

        day = max([start] + [placed[d] for d in task["depends_on"] if d in placed])
        last = min(task["due"] or date.max, start + timedelta(days=HORIZON_DAYS))
        while day <= last:
            cost = task["minutes"] + (break_minutes if used.get(day, 0) else 0)
            if used.get(day, 0) + cost <= daily_minutes:
                placed[task["id"]] = day
                used[day] = used.get(day, 0) + cost
                break
            day += timedelta(days=1)
        else:
            failed[task["id"]] = (
                "Deadline has passed" if task["due"] and task["due"] < start
                else "Not enough time before the deadline"
            )
    return placed, failed


def propose_schedule(db, user) -> models.Schedule:
    """Plan all open tasks from today. Saves a proposal; tasks stay unchanged."""
    tasks = list_tasks(db, user)
    open_tasks = [t for t in tasks if t.status in OPEN]
    items = [
        {"id": t.id, "minutes": t.estimated_minutes, "priority": t.priority,
         "due": t.due_date, "depends_on": t.depends_on}
        for t in open_tasks
    ]
    placed, failed = schedule(items, today_for(user), user.daily_available_minutes)
    by_id = {t.id: t for t in open_tasks}
    proposal = models.Schedule(
        user_id=user.id,
        items=[
            {"task_id": i, "title": by_id[i].title, "date": d.isoformat(),
             "previous_date": by_id[i].scheduled_date.isoformat()
             if by_id[i].scheduled_date else None}
            for i, d in sorted(placed.items(), key=lambda pair: (pair[1], pair[0]))
        ],
        unscheduled=[
            {"task_id": i, "title": by_id[i].title, "reason": reason}
            for i, reason in failed.items()
        ],
    )
    db.add(proposal)
    db.commit()
    return proposal


def approve_schedule(db, user, schedule_id: int) -> models.Schedule:
    proposal = owned(db, models.Schedule, schedule_id, user)
    if proposal.status != "proposed":
        raise HTTPException(409, "This schedule was already handled or is out of date.")
    newest = db.scalar(
        select(models.Schedule.id).where(models.Schedule.user_id == user.id)
        .order_by(models.Schedule.id.desc()).limit(1)
    )
    if proposal.id != newest:
        raise HTTPException(409, "A newer schedule exists. Review that one.")
    for item in proposal.items:
        task = db.get(models.Task, item["task_id"])
        if task and task.user_id == user.id and task.status in OPEN:
            task.scheduled_date = date.fromisoformat(item["date"])
    for item in proposal.unscheduled:
        task = db.get(models.Task, item["task_id"])
        if task and task.user_id == user.id:
            task.scheduled_date = None
    proposal.status = "approved"
    db.commit()
    return proposal
