package com.taskpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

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
        rows = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        ListView list = findViewById(R.id.tasks);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, view, position, id) -> options(tasks.get(position)));
        findViewById(R.id.add).setOnClickListener(v -> addTask());
        findViewById(R.id.plan).setOnClickListener(v -> startActivity(new Intent(this, PlanActivity.class)));
        findViewById(R.id.assistant).setOnClickListener(v -> startActivity(new Intent(this, ChatActivity.class)));
        findViewById(R.id.reschedule).setOnClickListener(v -> reschedule());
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
        new AlertDialog.Builder(this)
                .setTitle(task.title)
                .setPositiveButton("Complete", (d, w) -> Net.send(this, api.complete(task.id), r -> load()))
                .setNegativeButton("Delete", (d, w) -> confirmDelete(task))
                .setNeutralButton("Close", null)
                .show();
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
