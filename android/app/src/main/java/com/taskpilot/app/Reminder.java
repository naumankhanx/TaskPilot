package com.taskpilot.app;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.LocalDate;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One notification a day about today's and overdue tasks. It reads a copy of the task list
 * saved on the phone, so it works even when the server is off.
 */
public class Reminder extends BroadcastReceiver {
    private static final String CHANNEL = "daily";
    private static final String PERMISSION = "android.permission.POST_NOTIFICATIONS";

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("reminder", Context.MODE_PRIVATE);
    }

    static boolean enabled(Context context) {
        return prefs(context).getBoolean("enabled", false);
    }

    static int hour(Context context) {
        return prefs(context).getInt("hour", 9);
    }

    static void save(Context context, boolean enabled, int hour) {
        prefs(context).edit().putBoolean("enabled", enabled).putInt("hour", hour).apply();
        schedule(context);
    }

    /** Keeps "date|title" for every unfinished task that has a date. */
    static void remember(Context context, List<Api.Task> tasks) {
        Set<String> open = new HashSet<>();
        for (Api.Task task : tasks) {
            if ("completed".equals(task.status) || "cancelled".equals(task.status)) continue;
            String date = task.scheduled_date != null ? task.scheduled_date : task.due_date;
            if (date != null) open.add(date + "|" + task.title + "|" + task.id);
        }
        prefs(context).edit().putStringSet("tasks", open).apply();
    }

    /** Used on log out, so one account's tasks are never shown to another. */
    static void forgetTasks(Context context) {
        prefs(context).edit().remove("tasks").apply();
    }

    static void askPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[] {PERMISSION}, 1);
        }
    }

    static void schedule(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent alarm = PendingIntent.getBroadcast(context, 0, new Intent(context, Reminder.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        alarms.cancel(alarm);
        if (!enabled(context)) return;
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, hour(context));
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_MONTH, 1);
        // Inexact alarms save battery and need no special permission.
        alarms.setInexactRepeating(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(),
                AlarmManager.INTERVAL_DAY, alarm);
    }

    /** always: show a message even when nothing is due (used by the test button). */
    static void show(Context context, boolean always) {
        String today = LocalDate.now().toString();
        int due = 0;
        int late = 0;
        StringBuilder names = new StringBuilder();
        for (String entry : prefs(context).getStringSet("tasks", new HashSet<>())) {
            String[] parts = entry.split("\\|", 2);
            int compared = parts[0].compareTo(today);
            if (compared > 0) continue;
            if (compared == 0) due++;
            else late++;
            String title = parts[1].substring(0, parts[1].lastIndexOf('|'));
            names.append(title).append('\n');
        }
        if (due + late == 0 && !always) return;

        String summary = due + late == 0
                ? "Nothing is due today."
                : due + " for today, " + late + " overdue";
        NotificationManager manager =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, LoginActivity.class), PendingIntent.FLAG_IMMUTABLE);
        manager.notify(1, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle("TaskPilot: " + summary)
                .setContentText(names.toString().trim())
                .setStyle(new Notification.BigTextStyle().bigText(names.toString().trim()))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build());
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        // Alarms are cleared when the phone restarts.
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) schedule(context);
        else show(context, false);
    }
}
