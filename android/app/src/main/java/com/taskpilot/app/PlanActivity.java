package com.taskpilot.app;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Ask for a plan, let the user edit or untick tasks, then save only on approval. */
public class PlanActivity extends Activity {
    private final List<CheckBox> keep = new ArrayList<>();
    private final List<EditText> titles = new ArrayList<>();
    private final List<EditText> durations = new ArrayList<>();
    private Api.Plan plan;
    private Api api;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_plan);
        api = Net.api(this);
        findViewById(R.id.generate).setOnClickListener(v -> generate());
        findViewById(R.id.approve).setOnClickListener(v -> approve());
    }

    private String text(int id) {
        return ((EditText) findViewById(id)).getText().toString().trim();
    }

    private static int number(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void generate() {
        int minutes = number(text(R.id.minutes));
        if (text(R.id.goal).isEmpty() || text(R.id.deadline).isEmpty() || minutes < 15) {
            Net.toast(this, "Enter a goal, a deadline and at least 15 minutes per day.");
            return;
        }
        Button button = findViewById(R.id.generate);
        button.setEnabled(false);
        Net.send(this, api.generatePlan(Net.body("title", text(R.id.goal),
                        "deadline", text(R.id.deadline), "daily_available_minutes", minutes)),
                this::show, () -> button.setEnabled(true));
    }

    private void show(Api.Plan result) {
        plan = result;
        keep.clear();
        titles.clear();
        durations.clear();
        LinearLayout list = findViewById(R.id.proposed);
        list.removeAllViews();
        ((TextView) findViewById(R.id.notes)).setText(result.warnings.isEmpty()
                ? "Untick or edit tasks, then approve."
                : "Warnings:\n" + String.join("\n", result.warnings));

        for (int i = 0; i < result.tasks.size(); i++) {
            Api.PlanTask task = result.tasks.get(i);
            CheckBox box = new CheckBox(this);
            box.setChecked(true);
            String date = result.dates.get(i);
            box.setText(task.milestone + (date == null ? " (no date)" : " | " + date));
            EditText title = new EditText(this);
            title.setText(task.title);
            EditText minutes = new EditText(this);
            minutes.setInputType(InputType.TYPE_CLASS_NUMBER);
            minutes.setText(String.valueOf(task.estimated_minutes));
            minutes.setHint("Minutes");
            list.addView(box);
            list.addView(title);
            list.addView(minutes);
            keep.add(box);
            titles.add(title);
            durations.add(minutes);
        }
        findViewById(R.id.approve).setVisibility(View.VISIBLE);
    }

    private void approve() {
        Api.PlanApproval approval = new Api.PlanApproval();
        approval.title = plan.title;
        approval.description = plan.description;
        approval.deadline = plan.deadline;
        approval.daily_available_minutes = plan.daily_available_minutes;
        approval.tasks = new ArrayList<>();

        // Removing a task shifts positions, so dependencies are renumbered.
        Map<Integer, Integer> newPosition = new HashMap<>();
        for (int i = 0; i < plan.tasks.size(); i++) {
            if (!keep.get(i).isChecked()) continue;
            Api.PlanTask source = plan.tasks.get(i);
            Api.PlanTask task = new Api.PlanTask();
            task.title = titles.get(i).getText().toString().trim();
            task.estimated_minutes = number(durations.get(i).getText().toString());
            if (task.title.isEmpty() || task.estimated_minutes < 5 || task.estimated_minutes > 480) {
                Net.toast(this, "Each task needs a title and 5 to 480 minutes.");
                return;
            }
            task.description = source.description;
            task.milestone = source.milestone;
            task.priority = source.priority;
            task.depends_on = new ArrayList<>();
            for (Integer old : source.depends_on) {
                if (newPosition.containsKey(old)) task.depends_on.add(newPosition.get(old));
            }
            newPosition.put(i, approval.tasks.size());
            approval.tasks.add(task);
        }
        if (approval.tasks.isEmpty()) {
            Net.toast(this, "Keep at least one task.");
            return;
        }
        View button = findViewById(R.id.approve);
        button.setEnabled(false);
        Net.send(this, api.approvePlan(approval), saved -> {
            Net.toast(this, "Plan saved");
            finish();
        }, () -> button.setEnabled(true));
    }
}
