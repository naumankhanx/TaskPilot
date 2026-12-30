package com.taskpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/** Progress summary. Every number is counted from the user's saved tasks and goals. */
final class Progress {
    private Progress() { }

    static void show(Activity activity, Api api) {
        Net.send(activity, api.tasks(), tasks ->
                Net.send(activity, api.goals(), goals -> open(activity, tasks, goals)));
    }

    private static void open(Activity activity, List<Api.Task> tasks, List<Api.Goal> goals) {
        int total = 0;
        int done = 0;
        int overdue = 0;
        int lastWeek = 0;
        // The server stores completion times in UTC.
        String weekStart = LocalDate.now(ZoneOffset.UTC).minusDays(6).toString();
        for (Api.Task task : tasks) {
            if ("cancelled".equals(task.status)) continue;
            total++;
            if (task.overdue) overdue++;
            if ("completed".equals(task.status)) {
                done++;
                if (task.completed_at != null && task.completed_at.compareTo(weekStart) >= 0) lastWeek++;
            }
        }

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (20 * activity.getResources().getDisplayMetrics().density);
        list.setPadding(padding, padding, padding, padding);

        addBar(activity, list, "All tasks", total == 0 ? 0 : Math.round(100f * done / total));
        addText(activity, list, "Completed: " + done
                + "\nStill to do: " + (total - done)
                + "\nOverdue: " + overdue
                + "\nCompleted in the last 7 days: " + lastWeek);

        addText(activity, list, goals.isEmpty() ? "\nNo goals yet." : "\nGoals");
        for (Api.Goal goal : goals) {
            addBar(activity, list, goal.title, goal.progress_percent);
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        new AlertDialog.Builder(activity)
                .setTitle("Your progress")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .show();
    }

    private static void addText(Activity activity, LinearLayout list, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(16);
        list.addView(view);
    }

    private static void addBar(Activity activity, LinearLayout list, String label, int percent) {
        addText(activity, list, label + ": " + percent + "%");
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgress(percent);
        list.addView(bar);
    }
}
