package com.taskpilot.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

/** Assistant chat. Each message is handled on its own; there is no chat memory yet. */
public class ChatActivity extends Activity {
    private Api api;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_chat);
        api = Net.api(this);
        findViewById(R.id.send).setOnClickListener(v -> send(v));
    }

    private void send(View button) {
        EditText input = findViewById(R.id.message);
        String message = input.getText().toString().trim();
        if (message.isEmpty()) return;
        input.setText("");
        add("You: " + message);
        button.setEnabled(false);
        Net.send(this, api.chat(Net.body("message", message)), this::show, () -> button.setEnabled(true));
    }

    private void show(Api.Chat chat) {
        add("TaskPilot: " + chat.reply);
        if (chat.pending_action == null) return;
        int id = chat.pending_action.id;
        new AlertDialog.Builder(this)
                .setTitle("Confirm")
                .setMessage(chat.pending_action.description)
                .setCancelable(false)
                .setPositiveButton("Yes", (d, w) -> answer(id, true))
                .setNegativeButton("No", (d, w) -> answer(id, false))
                .show();
    }

    private void answer(int id, boolean approve) {
        Net.send(this, api.execute(Net.body("action_id", id, "approve", approve)),
                result -> add("TaskPilot: " + result.reply));
    }

    private void add(String line) {
        TextView history = findViewById(R.id.history);
        history.append(line + "\n\n");
        ScrollView scroll = findViewById(R.id.scroll);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }
}
