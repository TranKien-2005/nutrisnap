package com.example.nutrisnap.ui.meal;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.viewmodel.CaptureViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;

/**
 * U06 bước 1: chụp ảnh bằng app camera hệ thống hoặc chọn ảnh bằng Photo Picker, rồi gửi nhận diện.
 * Layout: res/layout/activity_capture.xml
 *
 * Dùng Activity Result API: kết quả được giao lại cả khi Activity bị tạo lại (xoay màn hình,
 * hệ thống tắt app ngầm khi đang ở app camera), Uri ảnh nằm trong SavedStateHandle của ViewModel.
 */
public class CaptureActivity extends BaseActivity {

    private static final int[] CHIP_IDS = {R.id.chipBreakfast, R.id.chipLunch, R.id.chipDinner, R.id.chipSnack};

    private CaptureViewModel vm;
    private com.example.nutrisnap.viewmodel.AiConsentViewModel aiConsent;

    // Phải đăng ký trước onStart (khai báo ở trường), KHÔNG đăng ký trong onClick
    private final ActivityResultLauncher<Uri> takePicture =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> vm.onCameraResult(success));
    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> vm.onPicked(uri));
    // Manifest có khai báo CAMERA (khung chụp CameraX) nên intent camera hệ thống cũng cần quyền này
    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) launchCamera();
                else Toast.makeText(this, R.string.snap_camera_denied, Toast.LENGTH_LONG).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_capture);
        vm = new ViewModelProvider(this).get(CaptureViewModel.class);
        aiConsent = new ViewModelProvider(this).get(com.example.nutrisnap.viewmodel.AiConsentViewModel.class);
        findViewById(R.id.btnCaptureConsent).setOnClickListener(v -> startActivity(new Intent(this,
                com.example.nutrisnap.ui.assistant.AssistantActivity.class).putExtra(
                com.example.nutrisnap.ui.assistant.AssistantActivity.EXTRA_SETTINGS,true)));
        aiConsent.state().observe(this,r -> {
            findViewById(R.id.btnCaptureConsent).setVisibility(aiConsent.accepted()?View.GONE:View.VISIBLE);
            updateRecognizeButton(findViewById(R.id.btnRecognize));
            findViewById(R.id.btnRetry).setEnabled(aiConsent.accepted());
        });

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationIcon(R.drawable.ic_chevron_left);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        ImageView ivPreview = findViewById(R.id.ivPreview);
        TextView tvHint = findViewById(R.id.tvHint);
        View layoutLoading = findViewById(R.id.layoutLoading);
        View cardError = findViewById(R.id.cardError);
        TextView tvError = findViewById(R.id.tvError);
        View btnRetry = findViewById(R.id.btnRetry);
        View btnRecognize = findViewById(R.id.btnRecognize);
        View btnTake = findViewById(R.id.btnTakePhoto);
        View btnGallery = findViewById(R.id.btnGallery);
        ChipGroup chips = findViewById(R.id.chipMealType);
        // Nhận diện bình thường mất 6–12 giây; quá 15 giây mới báo "máy chủ đang khởi động"
        SlowServerNotice slow = new SlowServerNotice(findViewById(R.id.tvSlow), 15_000, R.string.capture_slow);

        btnTake.setOnClickListener(v -> launchCamera());
        btnGallery.setOnClickListener(v -> pickImage.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build()));
        findViewById(R.id.btnCancel).setOnClickListener(v -> vm.cancel());
        btnRetry.setOnClickListener(v -> { if (aiConsent.accepted()) vm.recognize(); });
        btnRecognize.setOnClickListener(v -> { if (aiConsent.accepted()) vm.recognize(); });
        findViewById(R.id.btnManual).setOnClickListener(v -> {
            startActivity(RecognizeResultActivity.manualIntent(this, vm.mealType().getValue()));
        });

        chips.setOnCheckedStateChangeListener((group, checked) -> {
            if (checked.isEmpty()) return;
            for (int i = 0; i < CHIP_IDS.length; i++) {
                if (CHIP_IDS[i] == checked.get(0)) vm.setMealType(MealTypes.CODES[i]);
            }
        });
        vm.mealType().observe(this, code -> {
            int id = CHIP_IDS[MealTypes.indexOf(code)];
            if (chips.getCheckedChipId() != id) chips.check(id);
        });

        vm.sourceUri().observe(this, uri -> {
            tvHint.setVisibility(uri == null ? View.VISIBLE : View.GONE);
            if (uri == null) {
                ivPreview.setImageDrawable(null);
            } else {
                // Glide tự thu nhỏ ảnh theo kích thước ImageView (không giải mã ảnh 12 MP lên RAM)
                Glide.with(this).load(uri).diskCacheStrategy(DiskCacheStrategy.NONE).into(ivPreview);
            }
            updateRecognizeButton(btnRecognize);
        });

        vm.loading().observe(this, loading -> {
            layoutLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
            btnTake.setEnabled(!loading);
            btnGallery.setEnabled(!loading);
            chips.setEnabled(!loading);
            slow.setLoading(loading);
            updateRecognizeButton(btnRecognize);
        });

        vm.error().observe(this, err -> {
            cardError.setVisibility(err == null ? View.GONE : View.VISIBLE);
            if (err == null) return;
            tvError.setText(messageFor(err));
            // Hết lượt hôm nay / ảnh không đọc được: thử lại cũng vô ích
            boolean retryable = !err.is("SCAN_LIMIT_REACHED") && !err.is("LOCAL_IMAGE")
                    && !err.is("UNSUPPORTED_IMAGE") && !err.is("INVALID_IMAGE") && !err.is("IMAGE_TOO_LARGE");
            btnRetry.setVisibility(retryable ? View.VISIBLE : View.GONE);
            updateRecognizeButton(btnRecognize);
        });

        vm.recognized().observe(this, e -> {
            RecognizeResponse r = e.getIfNotHandled();
            if (r == null) return;
            if (r.scansLeftToday != null && r.scansLeftToday <= 5) {
                Toast.makeText(this, getString(R.string.scans_left, r.scansLeftToday), Toast.LENGTH_LONG).show();
            }
            startActivity(RecognizeResultActivity.resultIntent(this, r));
        });

        vm.notFood().observe(this, e -> {
            if (e.getIfNotHandled() == null) return;
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.not_food_title)
                    .setMessage(R.string.not_food_body)
                    .setPositiveButton(R.string.action_retake, (d, w) -> launchCamera())
                    .setNegativeButton(R.string.action_close, null)
                    .show();
        });
    }

    private void launchCamera() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            cameraPermission.launch(android.Manifest.permission.CAMERA);
            return;
        }
        try {
            takePicture.launch(vm.newCameraUri());
        } catch (ActivityNotFoundException | SecurityException e) {
            vm.onCameraResult(false);
            Toast.makeText(this, R.string.no_camera_app, Toast.LENGTH_LONG).show();
        } catch (IOException | IllegalArgumentException e) {
            Toast.makeText(this, R.string.camera_file_error, Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (aiConsent != null) aiConsent.load();
    }

    private void updateRecognizeButton(View btn) {
        btn.setEnabled(aiConsent != null && aiConsent.accepted());
        boolean show = vm.sourceUri().getValue() != null
                && !Boolean.TRUE.equals(vm.loading().getValue())
                && vm.error().getValue() == null;
        btn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** Thông báo tiếng Việt theo từng loại lỗi của U06. */
    private String messageFor(ApiError err) {
        if (err.kind == ApiError.Kind.NETWORK) return getString(R.string.err_network_scan);
        if (err.kind == ApiError.Kind.TIMEOUT) return getString(R.string.err_timeout_scan);
        if (err.is("AI_QUOTA_EXCEEDED")) return getString(R.string.err_ai_quota);
        if (err.is("IMAGE_TOO_LARGE")) return getString(R.string.err_image_too_large);
        return err.message;   // SCAN_LIMIT_REACHED, UNSUPPORTED_IMAGE...: câu tiếng Việt của server
    }
}
