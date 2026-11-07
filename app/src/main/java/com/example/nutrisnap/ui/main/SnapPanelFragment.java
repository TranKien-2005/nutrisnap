package com.example.nutrisnap.ui.main;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageCapture;
import androidx.camera.core.ImageCaptureException;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.ui.assistant.AssistantActivity;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.meal.RecognizeResultActivity;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.utils.NutritionCalculator.Nutrition;
import com.example.nutrisnap.utils.QuickSaveRule;
import com.example.nutrisnap.viewmodel.AiConsentViewModel;
import com.example.nutrisnap.viewmodel.CaptureViewModel;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * Phần 1: khung chụp ở đầu tab Hôm nay. Mở app -> bấm chụp -> Lưu bữa (2 chạm).
 *
 * Camera chỉ chạy khi tab Hôm nay đang hiện, app ở tiền cảnh, đã có quyền CAMERA và không có ảnh đang xử lý;
 * chuyển tab / mở màn khác / hiện thẻ kết quả thì tắt (HomeFragment gọi updateCamera khi ẩn hiện tab).
 * Nhận diện, giữ kết quả, lưu nhanh và hoàn tác nằm trong CaptureViewModel (giữ qua xoay màn hình).
 * Món chưa có số liệu dinh dưỡng thì không lưu nhanh: mở màn chỉnh sửa U07 như cũ.
 */
public class SnapPanelFragment extends Fragment {

    private static final Locale VI = new Locale("vi", "VN");
    private static final int[] CHIP_IDS = {R.id.chipSnapBreakfast, R.id.chipSnapLunch, R.id.chipSnapDinner, R.id.chipSnapSnack};
    private static final int UNDO_MS = 5000;

    private CaptureViewModel vm;
    private AiConsentViewModel aiConsent;
    @Nullable private ProcessCameraProvider provider;
    @Nullable private ImageCapture imageCapture;
    private boolean cameraBound;
    private boolean cameraReady;                // đã gắn xong camera: bấm chụp mới có tác dụng
    private boolean capturing;
    private boolean deniedForever;
    private boolean flying;                     // ảnh đang rơi xuống mâm sau khi lưu: chưa xóa ảnh
    @Nullable private Long scansNoticeFor;      // aiRequestId đã báo "còn N lượt quét"
    @Nullable private ObjectAnimator scanAnimator;
    @Nullable private SlowServerNotice slow;

    private final ActivityResultLauncher<String> cameraPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                deniedForever = !granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA);
                if (!granted) snack(getString(R.string.snap_camera_denied));
                render();
            });
    private final ActivityResultLauncher<PickVisualMediaRequest> pickImage =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> vm.onPicked(uri));

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_snap_panel, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        vm = new ViewModelProvider(this).get(CaptureViewModel.class);
        vm.setHoldResult(true);
        aiConsent = new ViewModelProvider(this).get(AiConsentViewModel.class);
        slow = new SlowServerNotice(v.findViewById(R.id.tvSnapSlow), 15_000, R.string.capture_slow);

        v.findViewById(R.id.btnSnapShutter).setOnClickListener(b -> shoot());
        v.findViewById(R.id.btnSnapGallery).setOnClickListener(b -> {
            if (!aiConsent.accepted()) { openConsent(); return; }
            pickImage.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        });
        View.OnClickListener manual = b -> startActivity(RecognizeResultActivity.manualIntent(requireContext(), vm.mealType().getValue()));
        v.findViewById(R.id.btnSnapManual).setOnClickListener(manual);
        v.findViewById(R.id.btnSnapErrorManual).setOnClickListener(manual);
        v.findViewById(R.id.btnSnapConsent).setOnClickListener(b -> openConsent());
        v.findViewById(R.id.btnSnapEnable).setOnClickListener(b -> {
            if (deniedForever) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null)));
            } else {
                cameraPermission.launch(Manifest.permission.CAMERA);
            }
        });
        v.findViewById(R.id.btnSnapCancel).setOnClickListener(b -> { vm.cancel(); vm.discardSource(); });
        v.findViewById(R.id.btnSnapRetry).setOnClickListener(b -> { if (aiConsent.accepted()) vm.recognize(); });
        v.findViewById(R.id.btnSnapErrorRetake).setOnClickListener(b -> vm.discardSource());
        v.findViewById(R.id.btnSnapRetake).setOnClickListener(b -> vm.discardResult());
        v.findViewById(R.id.btnSnapEdit).setOnClickListener(b -> openEditor());
        v.findViewById(R.id.btnSnapDinersMinus).setOnClickListener(b -> vm.setDiners(current(vm.diners().getValue()) - 1));
        v.findViewById(R.id.btnSnapDinersPlus).setOnClickListener(b -> vm.setDiners(current(vm.diners().getValue()) + 1));

        ChipGroup chips = v.findViewById(R.id.chipSnapMeal);
        chips.setOnCheckedStateChangeListener((group, checked) -> {
            if (checked.isEmpty()) return;
            for (int i = 0; i < CHIP_IDS.length; i++) if (CHIP_IDS[i] == checked.get(0)) vm.setMealType(MealTypes.CODES[i]);
        });
        vm.mealType().observe(getViewLifecycleOwner(), code -> {
            int id = CHIP_IDS[MealTypes.indexOf(code)];
            if (chips.getCheckedChipId() != id) chips.check(id);
        });

        vm.sourceUri().observe(getViewLifecycleOwner(), uri -> render());
        vm.loading().observe(getViewLifecycleOwner(), l -> render());
        vm.error().observe(getViewLifecycleOwner(), e -> render());
        vm.pendingResult().observe(getViewLifecycleOwner(), r -> render());
        vm.diners().observe(getViewLifecycleOwner(), n -> render());
        vm.saving().observe(getViewLifecycleOwner(), s -> v.findViewById(R.id.btnSnapSave).setEnabled(!Boolean.TRUE.equals(s)));
        aiConsent.state().observe(getViewLifecycleOwner(), r -> render());

        vm.notFood().observe(getViewLifecycleOwner(), e -> {
            if (e.getIfNotHandled() != null) snack(getString(R.string.snap_not_food));
        });
        vm.message().observe(getViewLifecycleOwner(), e -> {
            String m = e.getIfNotHandled();
            if (m != null) snack(getString(R.string.snap_save_failed, m));
        });
        vm.saved().observe(getViewLifecycleOwner(), e -> {
            MealOut meal = e.getIfNotHandled();
            if (meal != null) onSaved(meal);
        });
        vm.undone().observe(getViewLifecycleOwner(), e -> {
            if (e.getIfNotHandled() != null) snack(getString(R.string.snap_undone));
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        aiConsent.load();       // có thể vừa bật đồng ý AI ở màn khác
        render();
    }

    @Override
    public void onPause() {
        super.onPause();
        unbindCamera();
    }

    @Override
    public void onDestroyView() {
        stopScan();
        unbindCamera();
        provider = null;
        imageCapture = null;
        super.onDestroyView();
    }

    // ---------- Trạng thái hiển thị ----------

    private boolean hasCameraPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /** Tab Hôm nay đang bị ẩn (người dùng ở tab khác). */
    private boolean tabHidden() {
        Fragment parent = getParentFragment();
        return isHidden() || (parent != null && parent.isHidden());
    }

    /** Gọi lại mỗi khi tab ẩn / hiện. */
    public void updateCamera() {
        if (getView() != null) render();
    }

    /** Một chỗ quyết định phần nào hiện: camera / bàn ăn minh hoạ / ảnh đứng yên + quét / lỗi / thẻ kết quả. */
    private void render() {
        View v = getView();
        if (v == null) return;
        RecognizeResponse result = vm.pendingResult().getValue();
        boolean loading = Boolean.TRUE.equals(vm.loading().getValue());
        ApiError error = vm.error().getValue();
        Uri source = vm.sourceUri().getValue();
        boolean busy = result != null || loading || error != null || source != null;
        boolean permission = hasCameraPermission();
        boolean consentKnown = aiConsent.state().getValue() != null && aiConsent.state().getValue().data != null;
        boolean consent = aiConsent.accepted();

        // Ảnh đứng yên: ảnh gốc trên máy, không còn (gallery hết quyền đọc) thì dùng ảnh đã tải lên
        ImageView photo = v.findViewById(R.id.ivSnapPhoto);
        if (!flying) {
            photo.setVisibility(busy ? View.VISIBLE : View.GONE);
            if (busy) showPhoto(photo, source, result);
            else { Glide.with(this).clear(photo); photo.setTag(R.id.ivSnapPhoto, null); }
        }

        v.findViewById(R.id.previewSnap).setVisibility(!busy && permission ? View.VISIBLE : View.INVISIBLE);
        View off = v.findViewById(R.id.layoutSnapOff);
        off.setVisibility(!busy && !permission ? View.VISIBLE : View.GONE);
        ((TextView) v.findViewById(R.id.tvSnapOffHint)).setText(deniedForever ? R.string.snap_denied_hint : R.string.snap_enable_hint);
        ((TextView) v.findViewById(R.id.btnSnapEnable)).setText(deniedForever ? R.string.snap_open_settings : R.string.snap_enable_camera);

        v.findViewById(R.id.viewfinderSnap).setVisibility(result == null && error == null ? View.VISIBLE : View.GONE);
        v.findViewById(R.id.scrollSnapMeal).setVisibility(!busy ? View.VISIBLE : View.GONE);
        v.findViewById(R.id.layoutSnapControls).setVisibility(!busy ? View.VISIBLE : View.GONE);
        View shutter = v.findViewById(R.id.btnSnapShutter);
        shutter.setVisibility(permission ? View.VISIBLE : View.INVISIBLE);   // chưa đồng ý AI: bấm sẽ mở màn đồng ý
        setShutterReady(shutter, cameraReady);
        v.findViewById(R.id.btnSnapConsent).setVisibility(!busy && consentKnown && !consent ? View.VISIBLE : View.GONE);
        v.findViewById(R.id.btnSnapGallery).setAlpha(consent ? 1f : 0.5f);

        v.findViewById(R.id.layoutSnapLoading).setVisibility(loading ? View.VISIBLE : View.GONE);
        if (slow != null) slow.setLoading(loading);
        if (loading) startScan(v); else stopScan();

        View errorCard = v.findViewById(R.id.cardSnapError);
        errorCard.setVisibility(error != null && !loading ? View.VISIBLE : View.GONE);
        if (error != null) {
            ((TextView) v.findViewById(R.id.tvSnapError)).setText(messageFor(error));
            v.findViewById(R.id.btnSnapRetry).setVisibility(isRetryable(error) ? View.VISIBLE : View.GONE);
        }

        View card = v.findViewById(R.id.cardSnapResult);
        if (result != null && !loading) {
            if (card.getVisibility() != View.VISIBLE) slideUp(card);
            renderResult(v, result);
        } else {
            card.setVisibility(View.GONE);
        }

        boolean wantCamera = !busy && permission && isResumed() && !tabHidden();
        if (wantCamera) bindCamera(); else unbindCamera();
    }

    private void showPhoto(ImageView photo, @Nullable Uri source, @Nullable RecognizeResponse result) {
        Object model = source != null ? source : result != null ? result.imageUrl : null;
        if (model == null) return;
        Object tag = photo.getTag(R.id.ivSnapPhoto);
        if (model.equals(tag)) return;                // đã hiện đúng ảnh này: không tải lại mỗi lần render
        photo.setTag(R.id.ivSnapPhoto, model);
        photo.setAlpha(1f);
        photo.setScaleX(1f);
        photo.setScaleY(1f);
        photo.setTranslationY(0f);
        com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> req =
                Glide.with(this).load(model).diskCacheStrategy(DiskCacheStrategy.NONE);
        if (source != null && result != null && result.imageUrl != null) req = req.error(Glide.with(this).load(result.imageUrl));
        req.into(photo);
    }

    /** r: kết quả gốc của AI (cả mâm). Số hiện / lưu là phần của MỘT người (vm.myShare). */
    private void renderResult(View v, RecognizeResponse original) {
        RecognizeResponse r = vm.myShare();
        if (r == null) r = original;
        List<MealItemDraft> whole = QuickSaveRule.drafts(original);
        List<MealItemDraft> items = QuickSaveRule.drafts(r);
        Nutrition total = MealItemDraft.total(items);

        TextView comment = v.findViewById(R.id.tvSnapComment);
        boolean hasComment = original.comment != null && !original.comment.trim().isEmpty();
        comment.setVisibility(hasComment ? View.VISIBLE : View.GONE);
        if (hasComment) comment.setText(getString(R.string.snap_comment, original.comment.trim()));

        boolean shared = QuickSaveRule.hasShared(original);
        v.findViewById(R.id.layoutSnapDiners).setVisibility(shared ? View.VISIBLE : View.GONE);
        Integer diners = vm.diners().getValue();
        int n = diners != null ? diners : 1;
        ((TextView) v.findViewById(R.id.tvSnapDiners)).setText(String.valueOf(n));
        v.findViewById(R.id.btnSnapDinersMinus).setEnabled(n > 1);
        v.findViewById(R.id.btnSnapDinersPlus).setEnabled(n < QuickSaveRule.MAX_DINERS);
        ((TextView) v.findViewById(R.id.tvSnapKcal)).setText(getString(R.string.snap_result_title, fmt(total.kcal)));
        ((TextView) v.findViewById(R.id.tvSnapCount)).setText(getString(R.string.snap_result_count, items.size()));

        LinearLayout list = v.findViewById(R.id.llSnapItems);
        list.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(requireContext());
        for (int i = 0; i < items.size(); i++) {
            MealItemDraft d = items.get(i);
            boolean isShared = original.items.get(i).shared;
            boolean split = isShared && n > 1;
            View row = inf.inflate(R.layout.item_snap_food, list, false);
            ((TextView) row.findViewById(R.id.tvSnapFoodName)).setText(d.name);
            row.findViewById(R.id.tvSnapFoodTag).setVisibility(d.lowConfidence ? View.VISIBLE : View.GONE);
            row.findViewById(R.id.tvSnapFoodShared).setVisibility(isShared ? View.VISIBLE : View.GONE);
            Nutrition nu = d.hasDatabaseNutrition() ? d.nutrition() : null;
            String line;
            if (split) {
                String all = fmt(whole.get(i).grams);
                line = nu != null ? getString(R.string.snap_item_line_shared, fmt(d.grams), all, fmt(nu.kcal))
                        : getString(R.string.snap_item_line_shared_nodata, fmt(d.grams), all);
            } else {
                line = nu != null ? getString(R.string.snap_item_line, fmt(d.grams), fmt(nu.kcal))
                        : getString(R.string.snap_item_line_nodata, fmt(d.grams));
            }
            ((TextView) row.findViewById(R.id.tvSnapFoodLine)).setText(line);
            list.addView(row);
        }
        // Nhiều món: giới hạn khoảng 3 dòng rưỡi, phần còn lại cuộn trong thẻ (thẻ không che hết ảnh)
        View scroll = v.findViewById(R.id.scrollSnapItems);
        ViewGroup.LayoutParams lp = scroll.getLayoutParams();
        lp.height = items.size() > 3 ? (int) (165 * getResources().getDisplayMetrics().density) : ViewGroup.LayoutParams.WRAP_CONTENT;
        scroll.setLayoutParams(lp);

        boolean quick = QuickSaveRule.canQuickSave(r);
        v.findViewById(R.id.tvSnapMissing).setVisibility(QuickSaveRule.missingCount(r) > 0 ? View.VISIBLE : View.GONE);
        TextView save = v.findViewById(R.id.btnSnapSave);
        save.setText(quick ? R.string.snap_save : R.string.snap_finish);
        save.setOnClickListener(quick ? b -> { b.performHapticFeedback(HapticFeedbackConstants.CONFIRM); vm.quickSave(); }
                : b -> openEditor());
        v.findViewById(R.id.btnSnapEdit).setVisibility(quick ? View.VISIBLE : View.GONE);

        if (r.scansLeftToday != null && r.scansLeftToday <= 5 && r.aiRequestId != null && !r.aiRequestId.equals(scansNoticeFor)) {
            scansNoticeFor = r.aiRequestId;
            snack(getString(R.string.scans_left, r.scansLeftToday));
        }
    }

    // ---------- Camera ----------

    private void bindCamera() {
        if (cameraBound) return;
        cameraBound = true;
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(requireContext());
        future.addListener(() -> {
            View v = getView();
            if (v == null || !cameraBound) return;        // đã tắt trong lúc chờ
            try {
                provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(((PreviewView) v.findViewById(R.id.previewSnap)).getSurfaceProvider());
                imageCapture = new ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build();
                provider.unbindAll();
                provider.bindToLifecycle(getViewLifecycleOwner(), CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture);
                cameraReady = true;
                setShutterReady(v.findViewById(R.id.btnSnapShutter), true);
            } catch (Exception e) {                          // máy ảo / máy không có camera sau, camera đang bận
                cameraBound = false;
                cameraReady = false;
                imageCapture = null;
                snack(getString(R.string.snap_camera_error));
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }

    private void unbindCamera() {
        if (!cameraBound && provider == null) return;
        cameraBound = false;
        cameraReady = false;
        if (provider != null) provider.unbindAll();
        imageCapture = null;
        View v = getView();
        if (v != null) setShutterReady(v.findViewById(R.id.btnSnapShutter), false);
    }

    /** Camera chưa gắn xong (vừa quay lại tab): nút chụp mờ và không bấm được, tránh bấm mà không có gì xảy ra. */
    private static void setShutterReady(View shutter, boolean ready) {
        shutter.setEnabled(ready);
        shutter.setAlpha(ready ? 1f : 0.45f);
    }

    private void shoot() {
        if (!aiConsent.accepted()) { openConsent(); return; }
        ImageCapture capture = imageCapture;
        if (capture == null || capturing) return;
        File file;
        try {
            file = vm.newCaptureFile();
        } catch (IOException e) {
            snack(getString(R.string.camera_file_error));
            return;
        }
        capturing = true;
        View v = requireView();
        v.findViewById(R.id.btnSnapShutter).performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        flash(v.findViewById(R.id.previewSnap));
        capture.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(requireContext()), new ImageCapture.OnImageSavedCallback() {
                    @Override
                    public void onImageSaved(@NonNull ImageCapture.OutputFileResults out) {
                        capturing = false;
                        vm.onCaptured(file);             // tự gửi nhận diện, không cần bấm "Nhận diện"
                    }

                    @Override
                    public void onError(@NonNull ImageCaptureException e) {
                        capturing = false;
                        //noinspection ResultOfMethodCallIgnored
                        file.delete();
                        if (isAdded()) snack(getString(R.string.snap_capture_failed));
                    }
                });
    }

    // ---------- Hành động ----------

    private void openConsent() {
        startActivity(new Intent(requireContext(), AssistantActivity.class).putExtra(AssistantActivity.EXTRA_SETTINGS, true));
    }

    /** Sửa / Hoàn tất: mở màn chỉnh sửa U07 với kết quả này rồi bỏ thẻ (màn đó tự lưu). */
    private void openEditor() {
        RecognizeResponse r = vm.myShare();             // đã chia phần món dùng chung
        if (r == null) return;
        startActivity(RecognizeResultActivity.resultIntent(requireContext(), r));
        vm.discardResult();
    }

    /** Lưu xong: ảnh thu nhỏ rơi xuống mâm phía dưới, Snackbar có Hoàn tác 5 giây. */
    private void onSaved(MealOut meal) {
        View v = getView();
        if (v == null) return;
        ImageView photo = v.findViewById(R.id.ivSnapPhoto);
        flying = true;
        photo.setVisibility(View.VISIBLE);
        photo.animate().cancel();
        photo.animate().scaleX(0.22f).scaleY(0.22f).translationY(v.getHeight() * 0.55f).alpha(0f)
                .setDuration(520).setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    flying = false;
                    render();
                }).start();
        String[] types = getResources().getStringArray(R.array.meal_types);
        String type = types[MealTypes.indexOf(meal.mealType)].toLowerCase(VI);
        Snackbar.make(v, getString(R.string.snap_saved, type, fmt(meal.totalKcal)), UNDO_MS)
                .setAction(R.string.action_undo, b -> vm.undo(meal.id))
                .setAnchorView(requireActivity().findViewById(R.id.bottomNav)).show();
    }

    // ---------- Hiệu ứng ----------

    private void startScan(View v) {
        if (scanAnimator != null) return;
        View line = v.findViewById(R.id.viewSnapScan);
        line.setVisibility(View.VISIBLE);
        float top = 44 * getResources().getDisplayMetrics().density;
        scanAnimator = ObjectAnimator.ofFloat(line, View.TRANSLATION_Y, top, Math.max(top, v.getHeight() - top * 2.5f));
        scanAnimator.setDuration(1400);
        scanAnimator.setRepeatCount(ValueAnimator.INFINITE);
        scanAnimator.setRepeatMode(ValueAnimator.REVERSE);
        scanAnimator.setInterpolator(new DecelerateInterpolator());
        scanAnimator.start();
    }

    private void stopScan() {
        if (scanAnimator != null) scanAnimator.cancel();
        scanAnimator = null;
        View v = getView();
        if (v != null) v.findViewById(R.id.viewSnapScan).setVisibility(View.GONE);
    }

    private static void flash(View preview) {
        preview.animate().cancel();
        preview.setAlpha(0.35f);
        preview.animate().alpha(1f).setDuration(220).start();
    }

    private static void slideUp(View card) {
        card.setVisibility(View.VISIBLE);
        card.setTranslationY(card.getResources().getDisplayMetrics().density * 120);
        card.setAlpha(0f);
        card.animate().translationY(0f).alpha(1f).setDuration(320).setInterpolator(new DecelerateInterpolator()).start();
    }

    // ---------- Tiện ích ----------

    private void snack(String text) {
        View v = getView();
        if (v == null) return;
        Snackbar.make(v, text, Snackbar.LENGTH_LONG).setAnchorView(requireActivity().findViewById(R.id.bottomNav)).show();
    }

    private static boolean isRetryable(ApiError err) {
        return !err.is("SCAN_LIMIT_REACHED") && !err.is("LOCAL_IMAGE") && !err.is("UNSUPPORTED_IMAGE")
                && !err.is("INVALID_IMAGE") && !err.is("IMAGE_TOO_LARGE");
    }

    /** Cùng câu báo lỗi với màn chụp cũ (CaptureActivity). */
    private String messageFor(ApiError err) {
        if (err.kind == ApiError.Kind.NETWORK) return getString(R.string.err_network_scan);
        if (err.kind == ApiError.Kind.TIMEOUT) return getString(R.string.err_timeout_scan);
        if (err.is("AI_QUOTA_EXCEEDED")) return getString(R.string.err_ai_quota);
        if (err.is("IMAGE_TOO_LARGE")) return getString(R.string.err_image_too_large);
        return err.message;
    }

    private static int current(@Nullable Integer n) {
        return n != null ? n : 1;
    }

    private static String fmt(double value) {
        return String.format(VI, "%,d", Math.round(value));
    }
}
