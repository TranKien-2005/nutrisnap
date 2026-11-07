package com.example.nutrisnap.ui.settings;

import android.Manifest;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.os.LocaleListCompat;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.BuildConfig;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.reminder.ReminderScheduler;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.profile.ProfileActivity;
import com.example.nutrisnap.utils.AppSettings;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.AccountViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.OutputStream;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.ResponseBody;

/** Cài đặt (U21): giao diện, ngôn ngữ, nhắc nhở, xuất dữ liệu, xóa tài khoản. */
public class SettingsActivity extends BaseActivity {
    private AccountViewModel vm;
    private Uri exportTarget;
    private String pendingReminder;
    private MaterialSwitch pendingSwitch;
    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (pendingReminder == null) return;
                String type = pendingReminder;
                pendingReminder = null;
                if (granted) enable(type, true); else pendingSwitch.setChecked(false);
            });
    private final ActivityResultLauncher<String> saveExport = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/json"), uri -> {
                if (uri == null) return;
                exportTarget = uri;
                findViewById(R.id.btnSettingsExport).setEnabled(false);
                vm.export();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        vm = new ViewModelProvider(this).get(AccountViewModel.class);
        setupTheme();
        setupLanguage();
        setupReminder(AppSettings.MEAL, R.id.switchReminderMeal, R.id.btnReminderMeal);
        setupReminder(AppSettings.WATER, R.id.switchReminderWater, R.id.btnReminderWater);
        setupReminder(AppSettings.WEIGHT, R.id.switchReminderWeight, R.id.btnReminderWeight);
        findViewById(R.id.btnSettingsShare).setOnClickListener(v -> startActivity(new Intent(this, ProfileActivity.class)));
        findViewById(R.id.btnSettingsTerms).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.terms_title).setMessage(R.string.terms_body).setPositiveButton(android.R.string.ok, null).show());
        findViewById(R.id.btnSettingsExport).setOnClickListener(v -> saveExport.launch("nutrisnap_du_lieu.json"));
        findViewById(R.id.btnSettingsDelete).setOnClickListener(v -> confirmDelete());
        ((TextView) findViewById(R.id.tvSettingsVersion)).setText(getString(R.string.settings_version, BuildConfig.VERSION_NAME));
        vm.exported().observe(this, e -> { Resource<ResponseBody> r = e.getIfNotHandled(); if (r != null) onExported(r); });
        vm.deleted().observe(this, e -> { Resource<com.google.gson.JsonObject> r = e.getIfNotHandled(); if (r != null) onDeleted(r); });
    }

    private void setupTheme() {
        ChipGroup group = findViewById(R.id.chipsTheme);
        int mode = AppSettings.nightMode(this);
        group.check(mode == AppCompatDelegate.MODE_NIGHT_NO ? R.id.chipThemeLight
                : mode == AppCompatDelegate.MODE_NIGHT_YES ? R.id.chipThemeDark : R.id.chipThemeSystem);
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            AppSettings.setNightMode(this, id == R.id.chipThemeLight ? AppCompatDelegate.MODE_NIGHT_NO
                    : id == R.id.chipThemeDark ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
        });
    }

    private void setupLanguage() {
        ChipGroup group = findViewById(R.id.chipsLanguage);
        LocaleListCompat current = AppCompatDelegate.getApplicationLocales();
        String tag = current.isEmpty() ? "" : current.get(0).getLanguage();
        group.check(tag.equals("en") ? R.id.chipLangEn : tag.equals("vi") ? R.id.chipLangVi : R.id.chipLangSystem);
        group.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            int id = ids.get(0);
            AppCompatDelegate.setApplicationLocales(id == R.id.chipLangSystem ? LocaleListCompat.getEmptyLocaleList()
                    : LocaleListCompat.forLanguageTags(id == R.id.chipLangEn ? "en" : "vi"));
        });

        // Phần 2: giọng lời bình sau bữa (lưu trên máy, gửi kèm ảnh khi nhận diện)
        int[] voiceChips = {R.id.chipVoiceFriend, R.id.chipVoiceGrandma, R.id.chipVoiceChef};
        ChipGroup voices = findViewById(R.id.chipsVoice);
        String voice = com.example.nutrisnap.utils.AppSettings.commentVoice(this);
        for (int i = 0; i < voiceChips.length; i++) {
            if (com.example.nutrisnap.utils.AppSettings.VOICES[i].equals(voice)) voices.check(voiceChips[i]);
        }
        voices.setOnCheckedStateChangeListener((g, ids) -> {
            if (ids.isEmpty()) return;
            for (int i = 0; i < voiceChips.length; i++) {
                if (voiceChips[i] == ids.get(0)) {
                    com.example.nutrisnap.utils.AppSettings.setCommentVoice(this, com.example.nutrisnap.utils.AppSettings.VOICES[i]);
                }
            }
        });
    }

    private void setupReminder(String type, int switchId, int buttonId) {
        MaterialSwitch toggle = findViewById(switchId);
        MaterialButton time = findViewById(buttonId);
        time.setText(format(AppSettings.reminderMinutes(this, type)));
        toggle.setChecked(AppSettings.reminderOn(this, type));
        toggle.setOnCheckedChangeListener((b, on) -> {
            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(this,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                pendingReminder = type; pendingSwitch = toggle;
                permission.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
            enable(type, on);
        });
        time.setOnClickListener(v -> {
            int minutes = AppSettings.reminderMinutes(this, type);
            new TimePickerDialog(this, (p, h, m) -> {
                AppSettings.setReminderMinutes(this, type, h * 60 + m);
                time.setText(format(h * 60 + m));
                ReminderScheduler.schedule(this, type);
            }, minutes / 60, minutes % 60, true).show();
        });
    }

    private void enable(String type, boolean on) {
        AppSettings.setReminderOn(this, type, on);
        ReminderScheduler.schedule(this, type);
    }

    private static String format(int minutes) {
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    private void onExported(Resource<ResponseBody> r) {
        if (r.data == null || exportTarget == null) {
            findViewById(R.id.btnSettingsExport).setEnabled(true);
            Toast.makeText(this, r.error != null ? r.error.message : getString(R.string.settings_export_failed), Toast.LENGTH_LONG).show();
            return;
        }
        Uri target = exportTarget;
        ExecutorService worker = Executors.newSingleThreadExecutor();
        android.content.ContentResolver resolver = getApplicationContext().getContentResolver();
        Handler main = new Handler(Looper.getMainLooper());
        worker.execute(() -> {
            boolean saved = false;
            try (ResponseBody body = r.data; OutputStream out = resolver.openOutputStream(target)) {
                if (out != null) { out.write(body.bytes()); saved = true; }
            } catch (Exception ignored) {
                // Báo lỗi chung ở dưới, không ghi nội dung dữ liệu ra log.
            }
            boolean ok = saved;
            main.post(() -> {
                if (isDestroyed()) return;
                findViewById(R.id.btnSettingsExport).setEnabled(true);
                Toast.makeText(this, ok ? R.string.settings_export_done : R.string.settings_export_failed, Toast.LENGTH_LONG).show();
            });
            worker.shutdown();
        });
    }

    private void confirmDelete() {
        TextInputLayout box = new TextInputLayout(this);
        box.setHint(getString(R.string.settings_delete_password));
        box.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        TextInputEditText input = new TextInputEditText(box.getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(input);
        int pad = getResources().getDimensionPixelSize(R.dimen.screen_padding);
        box.setPadding(pad, pad, pad, 0);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(this).setTitle(R.string.settings_delete_title)
                .setMessage(R.string.settings_delete_body).setView(box)
                .setPositiveButton(R.string.settings_delete, null).setNegativeButton(android.R.string.cancel, null).create();
        dialog.setOnShowListener(d -> dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String password = input.getText() == null ? "" : input.getText().toString();
            if (password.isEmpty()) { box.setError(getString(R.string.settings_delete_password)); return; }
            vm.delete(password);
            dialog.dismiss();
        }));
        dialog.show();
    }

    private void onDeleted(Resource<com.google.gson.JsonObject> r) {
        if (r.error != null) { Toast.makeText(this, r.error.message, Toast.LENGTH_LONG).show(); return; }
        ReminderScheduler.cancelAll(this);
        ServiceLocator.session().clear();
        goToLogin(getString(R.string.settings_deleted));
    }
}
