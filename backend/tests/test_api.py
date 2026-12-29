import json
import os
import tempfile
from datetime import date, timedelta

os.environ["SECRET_KEY"] = "test-only-secret-key-that-is-long-enough"
os.environ["DATABASE_URL"] = f"sqlite:///{tempfile.mkdtemp()}/test.db"
os.environ["GEMINI_API_KEY"] = ""

import pytest
from fastapi.testclient import TestClient

from app import ai, services
from app.core import Base, engine
from app.main import app


class FakeAI:
    """Returns prepared answers, so tests use no API quota."""

    def __init__(self, *replies):
        self.replies = list(replies)
        self.prompts = []

    def generate_json(self, system, prompt):
        self.prompts.append(prompt)
        reply = self.replies.pop(0)
        return reply if isinstance(reply, str) else json.dumps(reply)


@pytest.fixture
def client():
    Base.metadata.drop_all(engine)
    with TestClient(app) as test_client:
        yield test_client
    app.dependency_overrides.clear()


def use_ai(*replies):
    fake = FakeAI(*replies)
    app.dependency_overrides[ai.get_provider] = lambda: fake
    return fake


def login(client, email="a@example.com"):
    body = {"name": "A", "email": email, "password": "password123"}
    token = client.post("/auth/register", json=body).json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


def add(client, auth, **fields):
    return client.post("/tasks", json={"title": "Database assignment", **fields}, headers=auth).json()


def test_register_login_and_errors(client):
    login(client)
    again = {"name": "B", "email": "A@example.com", "password": "password123"}
    assert client.post("/auth/register", json=again).status_code == 409
    good = {"email": "a@example.com", "password": "password123"}
    assert client.post("/auth/login", json=good).status_code == 200
    assert client.post("/auth/login", json={**good, "password": "wrong-one"}).status_code == 401
    assert client.get("/tasks").status_code == 401
    assert client.get("/tasks", headers={"Authorization": "Bearer junk"}).status_code == 401


def test_task_lifecycle(client):
    auth = login(client)
    task = add(client, auth, due_date="2000-01-01")
    assert task["overdue"] is True
    done = client.patch(f"/tasks/{task['id']}/complete", headers=auth).json()
    assert done["status"] == "completed" and done["completed_at"] and not done["overdue"]
    reopened = client.put(f"/tasks/{task['id']}", json={"status": "pending"}, headers=auth).json()
    assert reopened["completed_at"] is None
    assert client.put(f"/tasks/{task['id']}", json={"title": None}, headers=auth).status_code == 422
    assert client.delete(f"/tasks/{task['id']}", headers=auth).status_code == 204
    assert client.get("/tasks", headers=auth).json() == []


def test_users_cannot_touch_each_others_data(client):
    a = login(client)
    b = login(client, "b@example.com")
    task = add(client, a)
    goal = client.post("/goals", json={"title": "Mine"}, headers=a).json()
    url = f"/tasks/{task['id']}"
    assert client.get(url, headers=b).status_code == 404
    assert client.put(url, json={"title": "x"}, headers=b).status_code == 404
    assert client.delete(url, headers=b).status_code == 404
    assert client.get("/tasks", headers=b).json() == []
    stolen = {"title": "x", "goal_id": goal["id"]}
    assert client.post("/tasks", json=stolen, headers=b).status_code == 404


def test_scheduler_limits_and_dependencies():
    today = date(2027, 1, 1)

    def item(i, minutes, due=None, deps=(), priority=2):
        return {"id": i, "minutes": minutes, "due": due, "depends_on": list(deps), "priority": priority}

    placed, failed = services.schedule([item(1, 60), item(2, 60)], today, 120)
    assert placed[2] == today + timedelta(days=1)  # the break makes 130 > 120
    placed, _ = services.schedule([item(1, 90, deps=[2]), item(2, 90)], today, 120)
    assert placed[2] < placed[1]
    _, failed = services.schedule([item(1, 100, due=today), item(2, 100, due=today)], today, 120)
    assert list(failed) == [2]
    _, failed = services.schedule([item(1, 200), item(2, 30, deps=[1])], today, 120)
    assert set(failed) == {1, 2}
    _, failed = services.schedule([item(1, 30, deps=[2]), item(2, 30, deps=[1])], today, 120)
    assert set(failed) == {1, 2}


def test_schedule_needs_approval(client):
    auth = login(client)
    add(client, auth)
    old = client.post("/schedules/generate", headers=auth).json()
    new = client.post("/schedules/generate", headers=auth).json()
    assert client.get("/tasks", headers=auth).json()[0]["scheduled_date"] is None
    assert client.post(f"/schedules/{old['id']}/approve", headers=auth).status_code == 409
    assert client.post(f"/schedules/{new['id']}/approve", headers=auth).status_code == 200
    assert client.get("/tasks", headers=auth).json()[0]["scheduled_date"]


def test_plan_is_saved_only_after_approval(client):
    auth = login(client)
    deadline = (date.today() + timedelta(days=10)).isoformat()
    request = {"title": "Learn FastAPI", "deadline": deadline, "daily_available_minutes": 120}
    fake = use_ai("not json", {"tasks": [
        {"title": "Basics", "estimated_minutes": 60},
        {"title": "Project", "estimated_minutes": 90, "depends_on": [0]},
    ]})
    proposal = client.post("/ai/generate-plan", json=request, headers=auth).json()
    assert len(fake.prompts) == 2  # retried after bad JSON
    assert client.get("/tasks", headers=auth).json() == []

    approval = {**request, "tasks": proposal["tasks"]}
    assert client.post("/ai/approve-plan", json=approval, headers=auth).status_code == 201
    tasks = client.get("/tasks", headers=auth).json()
    ids = {t["title"]: t["id"] for t in tasks}
    assert {t["title"]: t["depends_on"] for t in tasks}["Project"] == [ids["Basics"]]


def test_invalid_ai_output_and_missing_key(client):
    auth = login(client)
    body = {"text": "learn python"}
    assert client.post("/ai/analyze-goal", json=body, headers=auth).status_code == 503
    use_ai("nope", "still nope")
    assert client.post("/ai/analyze-goal", json=body, headers=auth).status_code == 502


def test_agent_completes_task(client):
    auth = login(client)
    task = add(client, auth)
    use_ai(
        {"tool": "get_tasks"},
        {"tool": "update_task",
         "arguments": {"task_id": task["id"], "changes": {"status": "completed"}}},
        {"reply": "Marked it complete."},
    )
    answer = client.post("/ai/chat", json={"message": "I finished it"}, headers=auth).json()
    assert answer["pending_action"] is None
    assert client.get("/tasks", headers=auth).json()[0]["status"] == "completed"


def test_delete_waits_for_confirmation(client):
    auth = login(client)
    other = login(client, "b@example.com")
    task = add(client, auth)
    use_ai({"tool": "delete_task", "arguments": {"task_id": task["id"]}})
    answer = client.post("/ai/chat", json={"message": "delete it"}, headers=auth).json()
    action = {"action_id": answer["pending_action"]["id"], "approve": True}
    assert len(client.get("/tasks", headers=auth).json()) == 1
    assert client.post("/ai/execute-action", json=action, headers=other).status_code == 404
    assert client.post("/ai/execute-action", json=action, headers=auth).json()["reply"] == "Done."
    assert client.get("/tasks", headers=auth).json() == []
    assert client.post("/ai/execute-action", json=action, headers=auth).status_code == 409


def test_agent_cannot_reach_other_users(client):
    owner = login(client)
    attacker = login(client, "b@example.com")
    task = add(client, owner)
    fake = use_ai({"tool": "delete_task", "arguments": {"task_id": task["id"]}},
                  {"reply": "I could not find it."})
    answer = client.post("/ai/chat", json={"message": "delete"}, headers=attacker).json()
    assert answer["pending_action"] is None
    assert "Task not found" in fake.prompts[1]
