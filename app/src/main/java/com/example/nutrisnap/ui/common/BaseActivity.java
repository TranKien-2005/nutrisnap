package com.example.nutrisnap.ui.common;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.ui.auth.LoginActivity;

/**
 * Màn hình cần đăng nhập kế thừa lớp này: khi phiên hết hạn (refresh token cũng hết hạn,
 * bị thu hồi, tài khoản bị khóa) thì tự đưa người dùng về màn đăng nhập.
 */
public abstract class BaseActivity extends AppCompatActivity {

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ServiceLocator.session().sessionExpired().observe(this, event -> {
            String message = event.getIfNotHandled();
            if (message != null) goToLogin(message);
        });
    }

    protected void goToLogin(@Nullable String message) {
        if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        Intent i = new Intent(this, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(i);
        finish();
    }
}
