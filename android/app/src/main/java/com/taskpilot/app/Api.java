package com.taskpilot.app;

import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.PATCH;
import retrofit2.http.POST;
import retrofit2.http.PUT;
import retrofit2.http.Path;

/** The backend endpoints and the JSON shapes. Field names match the server. */
public interface Api {

    class Token { String access_token; }

    class Task {
        int id;
        String title;
        String status;
        int priority;
        int estimated_minutes;
        String due_date;
        String scheduled_date;
        boolean overdue;
        String completed_at;
    }

    class User {
        int daily_available_minutes;
        String timezone;
    }

    class Goal {
        String title;
        int progress_percent;
    }

    class PlanTask {
        String title;
        String description;
        String milestone;
        int priority;
        int estimated_minutes;
        List<Integer> depends_on;
    }

    class Plan {
        String title;
        String description;
        String deadline;
        int daily_available_minutes;
        List<PlanTask> tasks;
        List<String> dates;
        List<String> warnings;
    }

    class PlanApproval {
        String title;
        String description;
        String deadline;
        int daily_available_minutes;
        List<PlanTask> tasks;
    }

    class ScheduleItem {
        String title;
        String date;
        String previous_date;
        String reason;
    }

    class Schedule {
        int id;
        List<ScheduleItem> items;
        List<ScheduleItem> unscheduled;
    }

    class PendingAction { int id; String description; }

    class Chat { String reply; PendingAction pending_action; }

    @POST("auth/register") Call<Token> register(@Body Map<String, Object> body);
    @POST("auth/login") Call<Token> login(@Body Map<String, Object> body);

    @GET("auth/me") Call<User> me();
    @PUT("auth/me/preferences") Call<User> savePreferences(@Body Map<String, Object> body);

    @GET("goals") Call<List<Goal>> goals();

    @GET("tasks") Call<List<Task>> tasks();
    @PUT("tasks/{id}") Call<Task> updateTask(@Path("id") int id, @Body Map<String, Object> body);
    @POST("tasks") Call<Task> addTask(@Body Map<String, Object> body);
    @PATCH("tasks/{id}/complete") Call<Task> complete(@Path("id") int id);
    @DELETE("tasks/{id}") Call<Void> delete(@Path("id") int id);

    @POST("ai/generate-plan") Call<Plan> generatePlan(@Body Map<String, Object> body);
    @POST("ai/approve-plan") Call<Object> approvePlan(@Body PlanApproval body);
    @POST("ai/chat") Call<Chat> chat(@Body Map<String, Object> body);
    @POST("ai/execute-action") Call<Chat> execute(@Body Map<String, Object> body);

    @POST("schedules/generate") Call<Schedule> generateSchedule();
    @POST("schedules/{id}/approve") Call<Schedule> approveSchedule(@Path("id") int id);
}
