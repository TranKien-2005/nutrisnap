package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.bumptech.glide.Glide;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.CommunityFormat;
import com.example.nutrisnap.utils.ImageUtils;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.PostViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Viết bài / sửa bài (U25) và chia sẻ bữa ăn (U26). Ảnh được thu nhỏ, xoay đúng chiều và xóa EXIF/GPS trên máy
 * trước khi gửi; backend mã hóa lại một lần nữa. Bài được AI kiểm tra trong lúc chờ; kết quả hiện ngay.
 */
public class ComposePostActivity extends BaseActivity {
    private static final String EXTRA_MEAL = "meal_id", EXTRA_POST = "post";
    private static final String[] MEAL_FIELDS = {"items", "grams", "kcal", "macros", "photo"};
    private static final int[] MEAL_LABELS = {R.string.cm_share_items, R.string.cm_share_grams, R.string.cm_share_kcal,
            R.string.cm_share_macros, R.string.cm_share_photo};

    public static Intent create(Context c, @Nullable Long mealId) {
        Intent i = new Intent(c, ComposePostActivity.class);
        if (mealId != null) i.putExtra(EXTRA_MEAL, (long) mealId);
        return i;
    }

    public static Intent edit(Context c, Post p) {
        return new Intent(c, ComposePostActivity.class).putExtra(EXTRA_POST, ApiClient.GSON.toJson(p));
    }

    /** Ảnh: đã có trên server (path) hoặc tệp mới đã chuẩn hóa trong cache. */
    static final class Photo {
        @Nullable final String path, url;
        @Nullable final File file;
        Photo(@Nullable String path, @Nullable String url, @Nullable File file) { this.path = path; this.url = url; this.file = file; }
    }

    /** Bản nháp giữ qua xoay màn hình. */
    public static final class Draft extends ViewModel {
        final List<Photo> photos = new ArrayList<>();
        final Set<String> fields = new LinkedHashSet<>(java.util.Arrays.asList("items", "kcal", "photo"));
        @Nullable Integer topic;
        @Nullable Long mealId;
        boolean initialized;
        @Override protected void onCleared() { for (Photo p : photos) if (p.file != null) ImageUtils.deleteQuietly(p.file); }
    }

    private PostViewModel vm;
    private Draft draft;
    @Nullable private Post editing;
    private TextInputLayout contentLayout, topicLayout;
    private TextInputEditText content;
    private AutoCompleteTextView topicView;
    private LinearLayout photosBox;
    private TextView photoCount, checking;
    private MaterialButton submit, addPhoto;
    private List<CommunityModels.Topic> topics = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final ActivityResultLauncher<PickVisualMediaRequest> pick = registerForActivityResult(
            new ActivityResultContracts.PickMultipleVisualMedia(CommunityFormat.MAX_IMAGES), this::onPicked);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_compose_post);
        CommunityUi.systemBars(this);
        vm = new ViewModelProvider(this).get(PostViewModel.class);
        draft = new ViewModelProvider(this).get(Draft.class);
        String json = getIntent().getStringExtra(EXTRA_POST);
        editing = json == null ? null : ApiClient.GSON.fromJson(json, Post.class);

        MaterialToolbar bar = findViewById(R.id.toolbar);
        bar.setTitle(editing == null ? R.string.cm_compose_title : R.string.cm_edit_title);
        bar.setNavigationOnClickListener(v -> leave());
        contentLayout = findViewById(R.id.cpContentLayout);
        content = findViewById(R.id.cpContent);
        topicLayout = findViewById(R.id.cpTopicLayout);
        topicView = findViewById(R.id.cpTopic);
        photosBox = findViewById(R.id.cpPhotos);
        photoCount = findViewById(R.id.cpPhotoCount);
        checking = findViewById(R.id.cpChecking);
        submit = findViewById(R.id.cpSubmit);
        addPhoto = findViewById(R.id.cpAddPhoto);
        submit.setText(editing == null ? R.string.cm_compose_post : R.string.cm_compose_save);

        if (!draft.initialized) {
            draft.initialized = true;
            if (editing != null) {
                draft.topic = editing.topicId;
                // Bản sửa đang chờ/bị chặn: mở lại đúng nội dung vừa gửi để sửa tiếp.
                String text = editing.content;
                List<CommunityModels.Image> images = editing.images;
                com.google.gson.JsonObject pendingEdit = editing.editObject();
                if (pendingEdit != null && pendingEdit.has("content")) {
                    text = pendingEdit.get("content").getAsString();
                    images = ApiClient.GSON.fromJson(pendingEdit.get("images"),
                            new com.google.gson.reflect.TypeToken<List<CommunityModels.Image>>() { }.getType());
                }
                content.setText(text);
                if (images != null) for (CommunityModels.Image i : images) draft.photos.add(new Photo(i.path, i.url, null));
            } else if (getIntent().hasExtra(EXTRA_MEAL)) {
                draft.mealId = getIntent().getLongExtra(EXTRA_MEAL, 0);
                draft.topic = 1;
            }
        }

        addPhoto.setOnClickListener(v -> {
            int room = CommunityFormat.MAX_IMAGES - draft.photos.size() - (mealPhoto() ? 1 : 0);
            if (room <= 0) return;
            pick.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
        });
        submit.setOnClickListener(v -> submit());
        content.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence t, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence t, int a, int b, int c) { contentLayout.setError(null); }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { leave(); }
        });

        vm.status().observe(this, r -> { if (r != null && r.data != null) setTopics(r.data.topics); });
        vm.sending().observe(this, s -> {
            boolean on = Boolean.TRUE.equals(s);
            submit.setEnabled(!on);
            addPhoto.setEnabled(!on);
            content.setEnabled(!on);
            checking.setVisibility(on ? View.VISIBLE : View.GONE);
        });
        vm.submitted().observe(this, e -> {
            Resource<Post> r = e.getIfNotHandled();
            if (r == null) return;
            if (r.error != null) { CommunityUi.error(this, r.error); return; }
            done(r.data);
        });
        vm.meal().observe(this, this::renderMeal);
        vm.loadStatus();
        setupMeal();
        renderPhotos();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void setTopics(List<CommunityModels.Topic> list) {
        topics = list;
        List<String> labels = new ArrayList<>();
        for (CommunityModels.Topic t : list) labels.add(CommunityTopics.label(this, t.name));
        topicView.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels));
        topicView.setOnItemClickListener((parent, view, position, id) -> { draft.topic = list.get(position).id; topicLayout.setError(null); });
        for (CommunityModels.Topic t : list) if (draft.topic != null && t.id == draft.topic) topicView.setText(CommunityTopics.label(this, t.name), false);
    }

    // ---------- Ảnh ----------
    private boolean mealPhoto() {
        Resource<CommunityModels.MealPreview> r = vm.meal().getValue();
        boolean has = r != null && r.data != null && r.data.photoUrl != null;
        return draft.mealId != null && draft.fields.contains("photo") && has;
    }

    private void onPicked(List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return;
        int room = CommunityFormat.MAX_IMAGES - draft.photos.size() - (mealPhoto() ? 1 : 0);
        List<Uri> chosen = uris.subList(0, Math.min(room, uris.size()));
        addPhoto.setEnabled(false);
        io.execute(() -> {
            List<Photo> ready = new ArrayList<>();
            boolean failed = false;
            for (Uri u : chosen) {
                try { ready.add(new Photo(null, null, ImageUtils.prepareForUpload(getContentResolver(), u, getCacheDir()))); }
                catch (Exception ex) { failed = true; }
            }
            boolean anyFailed = failed;
            main.post(() -> {
                if (isFinishing()) { for (Photo p : ready) ImageUtils.deleteQuietly(p.file); return; }
                draft.photos.addAll(ready);
                addPhoto.setEnabled(true);
                if (anyFailed) Toast.makeText(this, R.string.cm_compose_image_error, Toast.LENGTH_LONG).show();
                renderPhotos();
            });
        });
    }

    private void renderPhotos() {
        photosBox.removeAllViews();
        int size = CommunityUi.dp(this, 120);
        for (Photo p : new ArrayList<>(draft.photos)) {
            FrameLayout cell = new FrameLayout(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMarginEnd(CommunityUi.dp(this, 8));
            photosBox.addView(cell, lp);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundResource(R.drawable.bg_cm_image);
            iv.setClipToOutline(true);
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            Glide.with(iv).load(p.file != null ? p.file : p.url).centerCrop().into(iv);
            ImageButton remove = new ImageButton(this);
            remove.setImageResource(R.drawable.ic_close);
            remove.setBackgroundResource(R.drawable.bg_cm_badge);
            remove.setContentDescription(getString(R.string.cm_compose_remove_photo));
            FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(CommunityUi.dp(this, 48), CommunityUi.dp(this, 48));
            rp.gravity = android.view.Gravity.END | android.view.Gravity.TOP;
            remove.setPadding(CommunityUi.dp(this, 12), CommunityUi.dp(this, 12), CommunityUi.dp(this, 12), CommunityUi.dp(this, 12));
            remove.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(remove, rp);
            remove.setOnClickListener(v -> {
                draft.photos.remove(p);
                if (p.file != null) ImageUtils.deleteQuietly(p.file);
                renderPhotos();
            });
        }
        int used = draft.photos.size() + (mealPhoto() ? 1 : 0);
        photoCount.setText(getString(R.string.cm_compose_photo_count, used, CommunityFormat.MAX_IMAGES));
        addPhoto.setEnabled(used < CommunityFormat.MAX_IMAGES && !vm.isSending());
    }

    // ---------- Bữa ăn ----------
    private void setupMeal() {
        View card = findViewById(R.id.cpMealCard);
        card.setVisibility(draft.mealId == null ? View.GONE : View.VISIBLE);
        if (draft.mealId == null) return;
        ChipGroup group = findViewById(R.id.cpMealFields);
        group.removeAllViews();
        for (int i = 0; i < MEAL_FIELDS.length; i++) {
            String f = MEAL_FIELDS[i];
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.chip_community_topic, group, false);
            chip.setId(View.generateViewId());
            chip.setText(MEAL_LABELS[i]);
            chip.setChecked(draft.fields.contains(f));
            chip.setOnCheckedChangeListener((b, on) -> {
                if (on) draft.fields.add(f); else draft.fields.remove(f);
                if (on && "photo".equals(f) && draft.photos.size() >= CommunityFormat.MAX_IMAGES) { draft.fields.remove(f); b.setChecked(false); }
                vm.previewMeal(draft.mealId, String.join(",", draft.fields));
                renderPhotos();
            });
            group.addView(chip);
        }
        findViewById(R.id.cpMealRemove).setOnClickListener(v -> { draft.mealId = null; setupMeal(); renderPhotos(); });
        if (vm.meal().getValue() == null) vm.previewMeal(draft.mealId, String.join(",", draft.fields));
    }

    private void renderMeal(@Nullable Resource<CommunityModels.MealPreview> r) {
        TextView title = findViewById(R.id.cpMealTitle), body = findViewById(R.id.cpMealBody);
        ImageView photo = findViewById(R.id.cpMealPhoto);
        if (r == null || draft.mealId == null) return;
        if (r.error != null) { title.setText(r.error.message); body.setText(""); return; }
        if (r.data == null || r.data.meal == null) return;
        renderPhotos();     // số ảnh phụ thuộc bữa có ảnh hay không
        title.setText(CommunityUi.mealTitle(this, r.data.meal));
        String text = CommunityUi.mealBody(this, r.data.meal);
        body.setText(text);
        body.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        boolean show = r.data.photoUrl != null && draft.fields.contains("photo");
        photo.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) Glide.with(photo).load(r.data.photoUrl).centerCrop().into(photo);
    }

    // ---------- Gửi ----------
    private void submit() {
        String text = content.getText() == null ? "" : content.getText().toString().trim();
        boolean ok = true;
        if (draft.topic == null) { topicLayout.setError(getString(R.string.cm_compose_topic_needed)); ok = false; }
        int images = draft.photos.size() + (mealPhoto() ? 1 : 0);
        if (!CommunityFormat.validPost(text, images)) {
            contentLayout.setError(getString(R.string.cm_compose_empty));
            ok = false;
        } else contentLayout.setError(null);
        if (!ok) return;
        List<File> files = new ArrayList<>();
        List<String> keep = new ArrayList<>();
        for (Photo p : draft.photos) { if (p.file != null) files.add(p.file); else if (p.path != null) keep.add(p.path); }
        if (editing == null) vm.create(draft.topic, text, draft.mealId, String.join(",", draft.fields), files);
        else vm.update(editing.id, draft.topic, text, keep, files);
    }

    private void done(@Nullable Post p) {
        String msg;
        String status = p == null ? CommunityModels.PENDING : p.shownStatus();
        String edit = p == null ? null : p.editStatusValue();
        if (editing != null && CommunityModels.PUBLISHED.equals(status) && edit == null) msg = getString(R.string.cm_result_edit_published);
        else if (editing != null && edit != null) msg = CommunityModels.BLOCKED.equals(edit)
                ? getString(R.string.cm_result_blocked, p.editReason() == null ? "" : p.editReason())
                : getString(CommunityModels.REVIEW.equals(edit) ? R.string.cm_result_review : R.string.cm_result_pending);
        else if (CommunityModels.PUBLISHED.equals(status)) msg = getString(R.string.cm_result_published);
        else if (CommunityModels.BLOCKED.equals(status)) msg = getString(R.string.cm_result_blocked, p.statusReason == null ? "" : p.statusReason);
        else if (CommunityModels.REVIEW.equals(status)) msg = getString(R.string.cm_result_review);
        else msg = getString(R.string.cm_result_pending);
        boolean blocked = CommunityModels.BLOCKED.equals(status) || CommunityModels.BLOCKED.equals(edit);
        if (blocked) {
            // Giữ màn soạn để sửa tiếp; bản bị chặn đã nằm trong Bài của tôi để khiếu nại nếu cần.
            CommunityUi.dialog(this).setIcon(R.drawable.ic_shield).setTitle(R.string.cm_post_title).setMessage(msg).setPositiveButton(android.R.string.ok, (d, w) -> {
                if (editing == null && p != null) { startActivity(edit(this, p)); finish(); }
            }).show();
            return;
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        setResult(RESULT_OK);
        finish();
    }

    private void leave() {
        boolean dirty = (content.getText() != null && content.getText().length() > 0 && editing == null) || hasNewPhotos();
        if (!dirty || vm.isSending()) { if (!vm.isSending()) finish(); return; }
        CommunityUi.dialog(this).setTitle(R.string.cm_design_confirm).setMessage(R.string.cm_compose_discard)
                .setPositiveButton(R.string.cm_compose_discard_yes, (d, w) -> finish())
                .setNegativeButton(R.string.cm_compose_keep, null).show();
    }

    private boolean hasNewPhotos() {
        for (Photo p : draft.photos) if (p.file != null) return true;
        return false;
    }
}
