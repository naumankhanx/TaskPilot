package com.taskpilot.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/** Builds the API client, stores the login token and handles errors in one place. */
final class Net {
    private Net() { }

    private static String token(Context context) {
        return context.getSharedPreferences("session", Context.MODE_PRIVATE).getString("token", null);
    }

    static boolean loggedIn(Context context) {
        return token(context) != null;
    }

    static void saveToken(Context context, String token) {
        if (token == null) Reminder.forgetTasks(context);
        context.getSharedPreferences("session", Context.MODE_PRIVATE).edit().putString("token", token).apply();
    }

    static Api api(Context context) {
        Context app = context.getApplicationContext();
        OkHttpClient client = new OkHttpClient.Builder()
                .readTimeout(90, TimeUnit.SECONDS)  // AI calls and sleeping free servers are slow
                .addInterceptor(chain -> {
                    Request.Builder request = chain.request().newBuilder();
                    String token = token(app);
                    if (token != null) request.header("Authorization", "Bearer " + token);
                    return chain.proceed(request.build());
                })
                .build();
        return new Retrofit.Builder()
                .baseUrl(app.getString(R.string.api_url))
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(Api.class);
    }

    static Map<String, Object> body(Object... pairs) {
        Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }

    static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show();
    }

    static <T> void send(Activity activity, Call<T> call, Consumer<T> onSuccess) {
        send(activity, call, onSuccess, () -> { });
    }

    /** onDone runs after success and failure, for example to enable a button again. */
    static <T> void send(Activity activity, Call<T> call, Consumer<T> onSuccess, Runnable onDone) {
        call.enqueue(new Callback<T>() {
            @Override
            public void onResponse(Call<T> c, Response<T> response) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                onDone.run();
                if (response.isSuccessful()) {
                    onSuccess.accept(response.body());
                } else if (response.code() == 401 && loggedIn(activity)) {
                    saveToken(activity, null);
                    Intent login = new Intent(activity, LoginActivity.class);
                    login.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    activity.startActivity(login);
                } else {
                    toast(activity, errorText(response));
                }
            }

            @Override
            public void onFailure(Call<T> c, Throwable error) {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                onDone.run();
                toast(activity, "Cannot reach the server: " + error.getMessage());
            }
        });
    }

    private static String errorText(Response<?> response) {
        try {
            Object detail = new JSONObject(response.errorBody().string()).get("detail");
            if (detail instanceof String) return (String) detail;
            return "Please check what you typed.";
        } catch (Exception ignored) {
            return "Error " + response.code();
        }
    }
}
