from contextlib import asynccontextmanager

from fastapi import Depends, FastAPI, HTTPException, Response
from sqlalchemy import select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from . import ai, models, schemas, services
from .core import Base, create_token, current_user, engine, get_db, passwords, today_for


@asynccontextmanager
async def lifespan(_app: FastAPI):
    # Fine for a first version. Use Alembic migrations once the schema changes.
    Base.metadata.create_all(engine)
    yield


app = FastAPI(title="TaskPilot API", lifespan=lifespan)

User = Depends(current_user)
DB = Depends(get_db)
Provider = Depends(ai.get_provider)


@app.get("/health")
def health():
    return {"status": "ok"}


# ---------- auth ----------

@app.post("/auth/register", response_model=schemas.Token, status_code=201)
def register(data: schemas.Register, db: Session = DB):
    user = models.User(name=data.name, email=data.email,
                       password_hash=passwords.hash(data.password))
    db.add(user)
    try:
        db.commit()
    except IntegrityError:
        raise HTTPException(409, "That email is already registered.")
    return schemas.Token(access_token=create_token(user.id))


@app.post("/auth/login", response_model=schemas.Token)
def login(data: schemas.Login, db: Session = DB):
    user = db.scalar(select(models.User).where(models.User.email == data.email))
    if user is None or not passwords.verify(data.password, user.password_hash):
        raise HTTPException(401, "Wrong email or password.")
    return schemas.Token(access_token=create_token(user.id))


@app.get("/auth/me", response_model=schemas.UserOut)
def me(user=User):
    return user


@app.put("/auth/me/preferences", response_model=schemas.UserOut)
def preferences(data: schemas.Preferences, user=User, db: Session = DB):
    user = db.get(models.User, user.id)
    user.daily_available_minutes = data.daily_available_minutes
    user.timezone = data.timezone
    db.commit()
    return user


# ---------- tasks ----------

@app.post("/tasks", response_model=schemas.TaskOut, status_code=201)
def create_task(data: schemas.TaskIn, user=User, db: Session = DB):
    return services.task_out(services.create_task(db, user, data), today_for(user))


@app.get("/tasks", response_model=list[schemas.TaskOut])
def get_tasks(status: schemas.Status | None = None, search: str | None = None,
              overdue: bool = False, user=User, db: Session = DB):
    today = today_for(user)
    return [services.task_out(t, today)
            for t in services.list_tasks(db, user, status, search, overdue)]


@app.get("/tasks/{task_id}", response_model=schemas.TaskOut)
def get_task(task_id: int, user=User, db: Session = DB):
    return services.task_out(services.owned(db, models.Task, task_id, user), today_for(user))


@app.put("/tasks/{task_id}", response_model=schemas.TaskOut)
def update_task(task_id: int, data: schemas.TaskUpdate, user=User, db: Session = DB):
    return services.task_out(services.update_task(db, user, task_id, data), today_for(user))


@app.patch("/tasks/{task_id}/complete", response_model=schemas.TaskOut)
def complete_task(task_id: int, user=User, db: Session = DB):
    change = schemas.TaskUpdate(status="completed")
    return services.task_out(services.update_task(db, user, task_id, change), today_for(user))


@app.delete("/tasks/{task_id}", status_code=204)
def delete_task(task_id: int, user=User, db: Session = DB):
    services.delete_task(db, user, task_id)
    return Response(status_code=204)


# ---------- goals ----------

def goal_out(goal: models.Goal) -> schemas.GoalOut:
    out = schemas.GoalOut.model_validate(goal)
    out.progress_percent = ai.goal_progress(goal)
    return out


@app.post("/goals", response_model=schemas.GoalOut, status_code=201)
def create_goal(data: schemas.GoalIn, user=User, db: Session = DB):
    goal = models.Goal(user_id=user.id, **data.model_dump())
    db.add(goal)
    db.commit()
    return goal_out(goal)


@app.get("/goals", response_model=list[schemas.GoalOut])
def get_goals(user=User, db: Session = DB):
    query = select(models.Goal).where(models.Goal.user_id == user.id).order_by(models.Goal.id)
    return [goal_out(g) for g in db.scalars(query)]


@app.get("/goals/{goal_id}", response_model=schemas.GoalOut)
def get_goal(goal_id: int, user=User, db: Session = DB):
    return goal_out(services.owned(db, models.Goal, goal_id, user))


@app.put("/goals/{goal_id}", response_model=schemas.GoalOut)
def update_goal(goal_id: int, data: schemas.GoalIn, user=User, db: Session = DB):
    goal = services.owned(db, models.Goal, goal_id, user)
    for key, value in data.model_dump().items():
        setattr(goal, key, value)
    db.commit()
    return goal_out(goal)


@app.delete("/goals/{goal_id}", status_code=204)
def delete_goal(goal_id: int, user=User, db: Session = DB):
    db.delete(services.owned(db, models.Goal, goal_id, user))
    db.commit()
    return Response(status_code=204)


# ---------- schedules ----------

@app.post("/schedules/generate", response_model=schemas.ScheduleOut, status_code=201)
def generate_schedule(user=User, db: Session = DB):
    return services.propose_schedule(db, user)


@app.get("/schedules", response_model=list[schemas.ScheduleOut])
def get_schedules(user=User, db: Session = DB):
    query = select(models.Schedule).where(models.Schedule.user_id == user.id)
    return list(db.scalars(query.order_by(models.Schedule.id.desc()).limit(20)))


@app.post("/schedules/{schedule_id}/approve", response_model=schemas.ScheduleOut)
def approve_schedule(schedule_id: int, user=User, db: Session = DB):
    return services.approve_schedule(db, user, schedule_id)


# ---------- AI ----------

@app.post("/ai/analyze-goal", response_model=schemas.GoalAnalysis)
def analyze_goal(data: schemas.GoalText, user=User, provider=Provider):
    return ai.analyze_goal(provider, user, data.text)


@app.post("/ai/generate-plan", response_model=schemas.PlanProposal)
def generate_plan(data: schemas.PlanRequest, user=User, provider=Provider):
    return ai.propose_plan(provider, user, data)


@app.post("/ai/approve-plan", response_model=schemas.GoalOut, status_code=201)
def approve_plan(data: schemas.PlanApproval, user=User, db: Session = DB):
    return goal_out(ai.save_plan(db, user, data))


@app.post("/ai/chat", response_model=schemas.ChatOut)
def chat(data: schemas.ChatIn, user=User, db: Session = DB, provider=Provider):
    return ai.chat(db, provider, user, data.message)


@app.post("/ai/execute-action", response_model=schemas.ChatOut)
def execute_action(data: schemas.Confirmation, user=User, db: Session = DB):
    return ai.confirm(db, user, data)
