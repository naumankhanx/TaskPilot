# TaskPilot (first version)

A task planner: describe a goal, review the AI's plan, approve it, and track the tasks.
FastAPI backend and a Java Android app.

## What works

- Register and log in (hashed passwords, login tokens, users see only their own data)
- Tasks and goals API; task list, add, complete and delete in the app
- AI goal analysis (API only) and AI plan proposals, saved only after approval
- A plain-Python scheduler with daily limits, breaks, deadlines and dependencies
- Rescheduling as a proposal you approve
- An assistant that calls tools and asks before deleting or changing important fields

## Run the backend (Windows)

```bash
cd backend
python -m venv venv
venv\Scripts\activate
pip install -r requirements.txt
copy .env.example .env
```

Fill in `SECRET_KEY` in `.env`. Add `GEMINI_API_KEY` and `GEMINI_MODEL` for the AI features.

```bash
uvicorn app.main:app --reload --host 0.0.0.0
```

API documentation: http://127.0.0.1:8000/docs

Run tests: `python -m pytest`

## Run the Android app

1. In `android/app/src/main/res/values/strings.xml`, set `api_url` to your laptop's IP address.
2. Open the `android` folder in Android Studio and let it sync.
3. Connect a phone on the same Wi-Fi with USB debugging on, then press Run.

Plain HTTP works in debug builds only. A release build needs an HTTPS address.

## Limits and next steps

- Daily time for rescheduling defaults to 120 minutes. Change it in `/docs` with
  `PUT /auth/me/preferences`; the app has no settings screen yet.
- The app has no screens yet for editing tasks, goals, preferences or progress.
- No reminders, charts or chat memory. Each chat message is handled on its own.
- The agent asks the model for a JSON tool choice, not the provider's native function calling,
  so another provider is easier to add.
- Android uses plain Activities. Material design and MVVM are still to do.
- There are no database migrations. After changing `models.py`, delete the local `taskpilot.db`.
- Free-tier Gemini content may be used by Google to improve its products. Avoid private data.
