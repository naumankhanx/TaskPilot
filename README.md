


# TaskPilot

A task planner: describe a goal, review the AI's plan, approve it, and track the tasks.
FastAPI backend and a Java Android app.
## Demo



https://github.com/user-attachments/assets/c360f52f-a092-49a4-94f2-b895151b8a18
## Screenshots

| Tasks | Add task | Progress | Schedule |
|---|---|---|---|
| <img src="screenshots/tasks.png" width="200"> | <img src="screenshots/add-task.png" width="200"> | <img src="screenshots/progress.png" width="200"> | <img src="screenshots/schedule.png" width="200"> |

## Features

- Register and log in (hashed passwords, login tokens, users see only their own data)
- Add, edit, complete, reopen and delete tasks
- AI goal planning: review, edit or untick the proposed tasks, then approve
- A plain-Python scheduler with daily limits, breaks, deadlines and dependencies
- Rescheduling as a proposal you approve
- An assistant that calls tools and asks before deleting or changing important fields
- Progress screen: overall and per-goal progress, overdue and recently completed tasks
- Settings: daily study minutes and timezone
- Daily reminder notification for today's and overdue tasks

## Tech stack

| Part | Tools |
|---|---|
| Android app | Java, XML layouts, Retrofit |
| Backend | Python, FastAPI, Pydantic, SQLAlchemy, SQLite |
| Security | Argon2 password hashing, JWT |
| AI | Google Gemini free tier, behind a separate AI layer |

## How it works

The Android app talks only to the backend. The backend checks who the user is, stores the data
and calls the AI, so the Gemini key never reaches the phone. The AI proposes plans and actions;
ordinary Python code validates them and does the scheduling.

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

1. In `android/app/src/main/res/values/strings.xml`, set `api_url`:
   `http://10.0.2.2:8000/` for the emulator, or your laptop's IP address for a real phone.
2. Open the `android` folder in Android Studio and let it sync.
3. Start an emulator (or connect a phone on the same Wi-Fi with USB debugging on), then press Run.

Plain HTTP works in debug builds only. A release build needs an HTTPS address.

## Limits

- The assistant has no chat memory. Each message is handled on its own.
- Goals cannot be edited in the app.
- Reminders use the task list from the last time the app was opened. Android may deliver them
  a little late to save battery.
- There are no database migrations. After changing `models.py`, delete the local `taskpilot.db`.
- Free-tier Gemini content may be used by Google to improve its products. Avoid private data.

## Future improvements

- Online hosting, MVVM and Material components
- Chat memory, voice input, calendar integration
- Native function calling and support for more AI providers
