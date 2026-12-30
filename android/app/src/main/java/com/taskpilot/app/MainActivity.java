package com.taskpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Dashboard and task list. */
public class MainActivity extends Activity {
    private final List<Api.Task> tasks = new ArrayList<>();
    private ArrayAdapter<String> rows;
    private Api api;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        api = Net.api(this);
        rows = new ArrayAdapter<String>(this, R.layout.row_task, R.id.row_text, new ArrayList<>()) {
            @Override
            public View getView(int position, View recycled, ViewGroup parent) {
                View row = super.getView(position, recycled, parent);
                Api.Task task = tasks.get(position);
                int color = "completed".equals(task.status) ? R.color.muted
                        : task.overdue ? R.color.danger : R.color.text;
                ((TextView) row.findViewById(R.id.row_text)).setTextColor(getContext().getColor(color));
                return row;
            }
        };
        ListView list = findViewById(R.id.tasks);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, position, id) -> options(tasks.get(position)));
        findViewById(R.id.add).setOnClickListener(v -> addTask());
        findViewById(R.id.plan).setOnClickListener(v -> startActivity(new Intent(this, PlanActivity.class)));
        findViewById(R.id.assistant).setOnClickListener(v -> startActivity(new Intent(this, ChatActivity.class)));
        findViewById(R.id.progress).setOnClickListener(v -> Progress.show(this, api));
        findViewById(R.id.settings).setOnClickListener(v -> settings());
        findViewById(R.id.reschedule).setOnClickListener(v -> reschedule());
        Reminder.schedule(this);
        findViewById(R.id.logout).setOnClickListener(v -> {
            Net.saveToken(this, null);
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        Net.send(this, api.tasks(), result -> {
            Reminder.remember(this, result);
            tasks.clear();
            tasks.addAll(result);
            rows.clear();
            int done = 0;
            int overdue = 0;
            for (Api.Task task : result) {
                if ("completed".equals(task.status)) done++;
                if (task.overdue) overdue++;
                String when = task.scheduled_date != null ? " | planned " + task.scheduled_date : "";
                String mark = "completed".equals(task.status) ? "\u2713 " : task.overdue ? "! " : "";
                rows.add(mark + task.title + "\n" + task.estimated_minutes + " min" + when);
            }
            ((TextView) findViewById(R.id.summary))
                    .setText(done + " of " + result.size() + " done, " + overdue + " overdue");
        });
    }

    private void addTask() {
        EditText input = new EditText(this);
        input.setHint("Task title");
        new AlertDialog.Builder(this)
                .setTitle("New task")
                .setView(input)
                .setPositiveButton("Add", (dialog, which) -> {
                    String title = input.getText().toString().trim();
                    if (!title.isEmpty()) {
                        Net.send(this, api.addTask(Net.body("title", title)), task -> load());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void options(Api.Task task) {
        boolean done = "completed".equals(task.status);
        new AlertDialog.Builder(this)
                .setTitle(task.title)
                .setPositiveButton(done ? "Reopen" : "Complete", (d, w) -> Net.send(this,
                        done ? api.updateTask(task.id, Net.body("status", "pending")) : api.complete(task.id),
                        r -> load()))
                .setNeutralButton("Edit", (d, w) -> editTask(task))
                .setNegativeButton("Delete", (d, w) -> confirmDelete(task))
                .show();
    }

    private static String textOf(View form, int id) {
        return ((EditText) form.findViewById(id)).getText().toString().trim();
    }

    private static void fill(View form, int id, String value) {
        ((EditText) form.findViewById(id)).setText(value);
    }

    private static int number(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void editTask(Api.Task task) {
        View form = getLayoutInflater().inflate(R.layout.dialog_edit_task, null);
        fill(form, R.id.edit_title, task.title);
        fill(form, R.id.edit_minutes, String.valueOf(task.estimated_minutes));
        fill(form, R.id.edit_due, task.due_date == null ? "" : task.due_date);
        Spinner priority = (Spinner) form.findViewById(R.id.edit_priority);
        priority.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[] {"High priority", "Medium priority", "Low priority"}));
        priority.setSelection(task.priority - 1);

        new AlertDialog.Builder(this)
                .setTitle("Edit task")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String title = textOf(form, R.id.edit_title);
                    int minutes = number(textOf(form, R.id.edit_minutes));
                    if (title.isEmpty() || minutes < 5 || minutes > 480) {
                        Net.toast(this, "Not saved. Enter a title and 5 to 480 minutes.");
                        return;
                    }
                    Map<String, Object> changes = Net.body("title", title,
                            "estimated_minutes", minutes,
                            "priority", priority.getSelectedItemPosition() + 1);
                    String due = textOf(form, R.id.edit_due);
                    if (!due.isEmpty()) changes.put("due_date", due);
                    Net.send(this, api.updateTask(task.id, changes), r -> load());
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void settings() {
        Net.send(this, api.me(), user -> {
            View form = getLayoutInflater().inflate(R.layout.dialog_settings, null);
            fill(form, R.id.setting_minutes, String.valueOf(user.daily_available_minutes));
            fill(form, R.id.setting_timezone, user.timezone);
            CheckBox remind = (CheckBox) form.findViewById(R.id.reminder_on);
            remind.setChecked(Reminder.enabled(this));
            fill(form, R.id.reminder_hour, String.valueOf(Reminder.hour(this)));
            form.findViewById(R.id.reminder_test).setOnClickListener(v -> {
                Reminder.askPermission(this);
                Reminder.show(this, true);
            });
            ScrollView scroll = new ScrollView(this);
            scroll.addView(form);
            new AlertDialog.Builder(this)
                    .setTitle("Settings")
                    .setView(scroll)
                    .setPositiveButton("Save", (d, w) -> {
                        int hour = number(textOf(form, R.id.reminder_hour));
                        if (hour < 0 || hour > 23) {
                            Net.toast(this, "Not saved. Enter a reminder hour from 0 to 23.");
                            return;
                        }
                        Reminder.save(this, remind.isChecked(), hour);
                        if (remind.isChecked()) Reminder.askPermission(this);
                        int minutes = number(textOf(form, R.id.setting_minutes));
                        if (minutes < 15 || minutes > 960) {
                            Net.toast(this, "Not saved. Enter 15 to 960 minutes.");
                            return;
                        }
                        Net.send(this, api.savePreferences(Net.body(
                                        "daily_available_minutes", minutes,
                                        "timezone", textOf(form, R.id.setting_timezone))),
                                r -> Net.toast(this, "Saved. Tap Reschedule to update your plan."));
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void confirmDelete(Api.Task task) {
        new AlertDialog.Builder(this)
                .setMessage("Delete \"" + task.title + "\"?")
                .setPositiveButton("Delete", (d, w) -> Net.send(this, api.delete(task.id), r -> load()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void reschedule() {
        Net.send(this, api.generateSchedule(), schedule -> {
            StringBuilder text = new StringBuilder();
            for (Api.ScheduleItem item : schedule.items) {
                text.append(item.title).append(": ");
                if (item.previous_date != null && !item.previous_date.equals(item.date)) {
                    text.append(item.previous_date).append(" \u2192 ");
                }
                text.append(item.date).append('\n');
            }
            for (Api.ScheduleItem item : schedule.unscheduled) {
                text.append(item.title).append(": not planned (").append(item.reason).append(")\n");
            }
            new AlertDialog.Builder(this)
                    .setTitle("Proposed schedule")
                    .setMessage(text.length() == 0 ? "No open tasks." : text)
                    .setPositiveButton("Approve",
                            (d, w) -> Net.send(this, api.approveSchedule(schedule.id), r -> load()))
                    .setNegativeButton("Keep current", null)
                    .show();
        });
    }
}
