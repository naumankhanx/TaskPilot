package com.taskpilot.app;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;

public class LoginActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Net.loggedIn(this)) {
            openMain();
            return;
        }
        setContentView(R.layout.activity_login);
        findViewById(R.id.login).setOnClickListener(v -> submit(false));
        findViewById(R.id.register).setOnClickListener(v -> submit(true));
    }

    private String text(int id) {
        return ((EditText) findViewById(id)).getText().toString().trim();
    }

    private void submit(boolean register) {
        String email = text(R.id.email);
        String password = ((EditText) findViewById(R.id.password)).getText().toString();
        if (email.isEmpty() || password.length() < 8 || (register && text(R.id.name).isEmpty())) {
            Net.toast(this, "Fill in the fields. The password needs 8 characters.");
            return;
        }
        Api api = Net.api(this);
        Net.send(this, register
                        ? api.register(Net.body("name", text(R.id.name), "email", email, "password", password))
                        : api.login(Net.body("email", email, "password", password)),
                token -> {
                    Net.saveToken(this, token.access_token);
                    openMain();
                });
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
