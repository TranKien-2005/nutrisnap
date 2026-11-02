package com.example.nutrisnap.ui.profile;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.ProfileModels.Goal;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.Profile;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.CalorieCalculator;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.ProfileViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.textfield.TextInputEditText;

import java.util.Calendar;
import java.util.Locale;

/** U05: xem hồ sơ, sửa, đổi mật khẩu, đăng xuất. Layout: res/layout/activity_profile.xml */
public class ProfileActivity extends BaseActivity {

    private static final Locale VI = new Locale("vi", "VN");
    private ProfileViewModel vm;
    private MaterialSwitch switchShare;
    private boolean bindingSwitch = false;
    private boolean hasAvatar = false;
    private final ActivityResultLauncher<PickVisualMediaRequest> pickAvatar =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) this.cropAvatar.launch(new Intent(this, AvatarCropActivity.class)
                        .putExtra(AvatarCropActivity.EXTRA_SOURCE, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            });
    private final ActivityResultLauncher<Intent> cropAvatar =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null) return;
                String path = result.getData().getStringExtra(AvatarCropActivity.EXTRA_RESULT_PATH);
                if (path != null) vm.uploadAvatar(new java.io.File(path));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);
        vm = new ViewModelProvider(this).get(ProfileViewModel.class);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> finish());

        switchShare = findViewById(R.id.switchShareImages);
        switchShare.setOnCheckedChangeListener((b, checked) -> {
            if (!bindingSwitch) vm.setShareImages(checked);
        });

        findViewById(R.id.layoutProfileAvatar).setOnClickListener(v -> showAvatarOptions());
        vm.avatarBusy().observe(this, busy ->
                findViewById(R.id.progressAvatar).setVisibility(Boolean.TRUE.equals(busy) ? View.VISIBLE : View.GONE));
        vm.avatarError().observe(this, e -> {
            String message = e.getIfNotHandled();
            if (message != null) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        });

        findViewById(R.id.btnEditProfile).setOnClickListener(v -> {
            Intent i = new Intent(this, ProfileSetupActivity.class);
            i.putExtra(ProfileSetupActivity.EXTRA_EDIT, true);
            startActivity(i);
        });
        findViewById(R.id.btnChangePassword).setOnClickListener(v -> showChangePasswordDialog());
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, com.example.nutrisnap.ui.settings.SettingsActivity.class)));
        findViewById(R.id.btnLogout).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.logout_confirm_title)
                .setMessage(R.string.logout_confirm_body)
                .setPositiveButton(R.string.action_logout, (d, w) -> vm.logout())
                .setNegativeButton(R.string.action_cancel, null)
                .show());

        vm.me().observe(this, r -> {
            if (r == null) return;
            if (r.data != null) render(r.data);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                Toast.makeText(this, r.error.message, Toast.LENGTH_LONG).show();
            }
        });
        vm.loggedOut().observe(this, e -> {
            if (e.getIfNotHandled() != null) goToLogin(null);
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        vm.load();   // tải lại sau khi sửa hồ sơ
    }

    private void showAvatarOptions() {
        if (!hasAvatar) {
            launchAvatarPicker();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.cd_avatar)
                .setItems(new CharSequence[]{getString(R.string.avatar_choose), getString(R.string.avatar_remove)}, (d, which) -> {
                    if (which == 0) launchAvatarPicker();
                    else vm.deleteAvatar();
                })
                .show();
    }

    private void launchAvatarPicker() {
        pickAvatar.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void render(MeResponse me) {
        Profile p = me.profile;
        Goal g = me.goal;
        String name = p != null && p.displayName != null && !p.displayName.isEmpty() ? p.displayName : getString(R.string.no_name);
        ((TextView) findViewById(R.id.tvName)).setText(name);
        ((TextView) findViewById(R.id.tvProfileInitial)).setText(name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase());
        ((TextView) findViewById(R.id.tvEmail)).setText(me.email);
        hasAvatar = me.avatarUrl != null;
        AvatarLoader.show(findViewById(R.id.ivProfileAvatar), me);

        StringBuilder body = new StringBuilder();
        if (p != null && p.heightCm != null && p.weightKg != null) {
            body.append("male".equals(p.gender) ? "Nam" : "female".equals(p.gender) ? "Nữ" : "");
            Integer age = age(p.birthDate);
            if (age != null) body.append(" · ").append(age).append(" tuổi");
            double bmi = CalorieCalculator.bmi(p.weightKg, p.heightCm);
            ((TextView) findViewById(R.id.tvStatHeight)).setText(String.format(VI, "%.0f cm", p.heightCm));
            ((TextView) findViewById(R.id.tvStatWeight)).setText(String.format(VI, "%.1f kg", p.weightKg));
            ((TextView) findViewById(R.id.tvStatBmi)).setText(String.format(VI, "%.1f", bmi));
        }
        findViewById(R.id.layoutBodyStats).setVisibility(body.length() > 0 ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.tvBodyInfo)).setText(body.length() > 0 ? body : getString(R.string.profile_incomplete));
        ((TextView) findViewById(R.id.tvGoalInfo)).setText(g == null ? getString(R.string.no_goal)
                : getString(R.string.goal_summary, goalName(g.goalType), String.format(VI, "%,.0f", g.dailyKcal)));

        bindingSwitch = true;
        switchShare.setChecked(p != null && p.shareImagesForTraining);
        bindingSwitch = false;
    }

    private void showChangePasswordDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_change_password, null);
        TextInputEditText etCurrent = view.findViewById(R.id.etCurrent);
        TextInputEditText etNew = view.findViewById(R.id.etNew);
        TextInputEditText etConfirm = view.findViewById(R.id.etConfirm);
        TextView tvError = view.findViewById(R.id.tvError);
        View progress = view.findViewById(R.id.progress);

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.action_change_password)
                .setView(view)
                .setPositiveButton(R.string.action_save, null)   // gán sau để không tự đóng khi có lỗi
                .setNegativeButton(R.string.action_cancel, null)
                .create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v ->
                vm.changePassword(str(etCurrent), str(etNew), str(etConfirm))));

        vm.passwordFormError().observe(this, err -> {
            tvError.setVisibility(err != null ? View.VISIBLE : View.GONE);
            tvError.setText(err);
        });
        vm.passwordState().observe(this, r -> {
            if (r == null || !dialog.isShowing()) return;
            progress.setVisibility(r.isLoading() ? View.VISIBLE : View.GONE);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!r.isLoading());
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setVisibility(View.VISIBLE);
                tvError.setText(r.error.message);
            } else if (r.status == Resource.Status.SUCCESS) {
                Toast.makeText(this, R.string.password_changed, Toast.LENGTH_LONG).show();
                dialog.dismiss();
            }
        });
        dialog.setOnDismissListener(d -> {
            vm.passwordState().removeObservers(this);
            vm.passwordFormError().removeObservers(this);
        });
        dialog.show();
    }

    private static String str(TextInputEditText et) {
        return et.getText() == null ? "" : et.getText().toString();
    }

    private static Integer age(String birth) {
        if (birth == null || birth.length() < 10) return null;
        Calendar now = Calendar.getInstance();
        return CalorieCalculator.ageOn(Integer.parseInt(birth.substring(0, 4)), Integer.parseInt(birth.substring(5, 7)),
                Integer.parseInt(birth.substring(8, 10)), now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1,
                now.get(Calendar.DAY_OF_MONTH));
    }

    private String goalName(String type) {
        if ("lose".equals(type)) return getString(R.string.goal_lose);
        if ("gain".equals(type)) return getString(R.string.goal_gain);
        if ("muscle".equals(type)) return getString(R.string.goal_muscle);
        return getString(R.string.goal_maintain);
    }
}
