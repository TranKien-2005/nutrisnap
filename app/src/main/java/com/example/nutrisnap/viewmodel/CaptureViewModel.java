package com.example.nutrisnap.viewmodel;

import android.app.Application;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.FileProvider;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.ImageUtils;
import com.example.nutrisnap.utils.MealTypes;
import com.example.nutrisnap.utils.QuickSaveRule;
import com.example.nutrisnap.utils.Resource;

import java.io.File;
import java.io.IOException;
import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import retrofit2.Call;

/**
 * Màn chụp / chọn ảnh (U06, bước 1).
 *
 * Giữ trạng thái bằng SavedStateHandle (còn nguyên khi xoay màn hình VÀ khi hệ thống tắt app ngầm
 * lúc người dùng đang ở app camera để giải phóng RAM):
 * - pending_camera_uri: file đang chờ app camera ghi ảnh vào
 * - source_uri: ảnh đã chụp / chọn, dùng để gửi lại khi lỗi
 * - meal_type: loại bữa người dùng chọn
 * - pending_result: kết quả nhận diện đang hiện trên thẻ ở khung chụp (Phần 1), chờ Lưu / Sửa / Chụp lại
 *
 * Dùng cho cả CaptureActivity (mở màn kết quả ngay) và khung chụp ở tab Hôm nay (holdResult = true:
 * giữ kết quả và ảnh gốc để hiện thẻ, lưu một chạm, hoàn tác).
 */
public class CaptureViewModel extends AndroidViewModel {

    private static final String KEY_PENDING = "pending_camera_uri";
    private static final String KEY_SOURCE = "source_uri";
    private static final String KEY_MEAL_TYPE = "meal_type";
    private static final String KEY_RESULT = "pending_result";
    private static final String KEY_DINERS = "diners";
    private static final String CAPTURE_DIR = "captures";   // khớp res/xml/file_paths.xml

    private final SavedStateHandle state;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<ApiError> error = new MutableLiveData<>();
    private final MutableLiveData<Event<RecognizeResponse>> recognized = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> notFood = new MutableLiveData<>();
    private final MutableLiveData<RecognizeResponse> pending = new MutableLiveData<>();
    private final MutableLiveData<Boolean> saving = new MutableLiveData<>(false);
    private final MutableLiveData<Event<MealOut>> saved = new MutableLiveData<>();
    private final MutableLiveData<Event<String>> message = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> undone = new MutableLiveData<>();
    private boolean holdResult;

    @Nullable private Call<RecognizeResponse> call;
    @Nullable private File uploadFile;
    private int attempt = 0;   // tăng mỗi lần gửi / hủy: kết quả của lần cũ bị bỏ qua

    public CaptureViewModel(@NonNull Application app, @NonNull SavedStateHandle state) {
        super(app);
        this.state = state;
        if (!state.contains(KEY_MEAL_TYPE)) {
            state.set(KEY_MEAL_TYPE, MealTypes.byHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)));
        }
        String json = state.get(KEY_RESULT);
        if (json != null) pending.setValue(ApiClient.GSON.fromJson(json, RecognizeResponse.class));
        if (state.get(KEY_SOURCE) == null && state.get(KEY_PENDING) == null) {
            cleanCaptureDir();   // dọn ảnh tạm còn sót từ lần trước (app bị tắt giữa chừng)
        }
        ServiceLocator.meals().wakeUp();   // đánh thức Render trong lúc người dùng chụp ảnh
    }

    public LiveData<Uri> sourceUri() { return state.getLiveData(KEY_SOURCE); }
    public LiveData<String> mealType() { return state.getLiveData(KEY_MEAL_TYPE); }
    public LiveData<Boolean> loading() { return loading; }
    public LiveData<ApiError> error() { return error; }
    public LiveData<Event<RecognizeResponse>> recognized() { return recognized; }
    public LiveData<Event<Boolean>> notFood() { return notFood; }
    public LiveData<RecognizeResponse> pendingResult() { return pending; }
    public LiveData<Boolean> saving() { return saving; }
    public LiveData<Event<MealOut>> saved() { return saved; }
    public LiveData<Event<String>> message() { return message; }
    public LiveData<Event<Boolean>> undone() { return undone; }
    public LiveData<Integer> diners() { return state.getLiveData(KEY_DINERS, 1); }

    /** Số người ăn chung mâm (Phần 2): chia số gam của món dùng chung. 1..12. */
    public void setDiners(int n) {
        state.set(KEY_DINERS, Math.max(1, Math.min(QuickSaveRule.MAX_DINERS, n)));
    }

    private int dinersValue() {
        Integer n = state.get(KEY_DINERS);
        return n != null ? n : 1;
    }

    /** Kết quả đang chờ, đã chia phần món dùng chung theo số người ăn (dùng để hiện, lưu nhanh, mở màn sửa). */
    @Nullable
    public RecognizeResponse myShare() {
        RecognizeResponse r = pending.getValue();
        return r != null ? QuickSaveRule.forDiners(r, dinersValue()) : null;
    }

    /** Khung chụp ở tab Hôm nay: giữ kết quả để hiện thẻ thay vì mở màn kết quả. */
    public void setHoldResult(boolean hold) {
        holdResult = hold;
    }

    public void setMealType(String code) {
        state.set(KEY_MEAL_TYPE, code);
    }

    // ---------- Chụp / chọn ảnh ----------

    /** Tạo file trống trong cache/captures và Uri content:// (FileProvider) để app camera ghi vào. */
    public Uri newCameraUri() throws IOException {
        File dir = captureDir();
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Không tạo được thư mục ảnh tạm");
        File f = new File(dir, "camera_" + System.currentTimeMillis() + ".jpg");
        Uri uri = FileProvider.getUriForFile(getApplication(),
                getApplication().getPackageName() + ".fileprovider", f);
        state.set(KEY_PENDING, uri);
        return uri;
    }

    /** Kết quả từ app camera. Hủy (success = false): xóa file trống, giữ nguyên ảnh cũ. */
    public void onCameraResult(boolean success) {
        Uri pending = state.get(KEY_PENDING);
        state.set(KEY_PENDING, null);
        if (pending == null) return;
        if (success) {
            setSource(pending);
        } else {
            deleteOwnFile(pending);
        }
    }

    /** File trống cho CameraX ghi ảnh vào (cùng thư mục ảnh tạm, được dọn như ảnh từ app camera). */
    public File newCaptureFile() throws IOException {
        File dir = captureDir();
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("Không tạo được thư mục ảnh tạm");
        return new File(dir, "snap_" + System.currentTimeMillis() + ".jpg");
    }

    /** CameraX đã ghi xong ảnh: dùng Uri FileProvider để mọi bước sau giống ảnh từ app camera. */
    public void onCaptured(@NonNull File file) {
        setSource(FileProvider.getUriForFile(getApplication(),
                getApplication().getPackageName() + ".fileprovider", file));
    }

    /** Kết quả từ Photo Picker; null = người dùng hủy. */
    public void onPicked(@Nullable Uri uri) {
        if (uri != null) setSource(uri);
    }

    private void setSource(Uri uri) {
        Uri old = state.get(KEY_SOURCE);
        if (old != null && !old.equals(uri)) deleteOwnFile(old);
        state.set(KEY_SOURCE, uri);
        error.setValue(null);
        recognize();
    }

    // ---------- Gửi nhận diện ----------

    public void recognize() {
        Uri source = state.get(KEY_SOURCE);
        if (source == null || Boolean.TRUE.equals(loading.getValue())) return;
        final int myAttempt = ++attempt;
        final String mealType = state.get(KEY_MEAL_TYPE);
        loading.setValue(true);
        error.setValue(null);

        // Giải mã + thu nhỏ ảnh ở luồng nền, gửi ở luồng chính (Retrofit tự chạy nền)
        io.execute(() -> {
            File prepared;
            try {
                prepared = ImageUtils.prepareForUpload(getApplication().getContentResolver(), source, captureDir());
            } catch (IOException | SecurityException e) {
                main.post(() -> {
                    if (myAttempt != attempt) return;
                    loading.setValue(false);
                    error.setValue(new ApiError(ApiError.Kind.UNKNOWN, 0, "LOCAL_IMAGE",
                            "Không đọc được ảnh này. Hãy chụp lại hoặc chọn ảnh khác."));
                });
                return;
            }
            main.post(() -> {
                if (myAttempt != attempt) {          // người dùng đã bấm Hủy trong lúc xử lý ảnh
                    ImageUtils.deleteQuietly(prepared);
                    return;
                }
                uploadFile = prepared;
                call = ServiceLocator.meals().recognize(prepared, mealType,
                        com.example.nutrisnap.utils.AppSettings.commentVoice(getApplication()), r -> onResult(myAttempt, r));
            });
        });
    }

    private void onResult(int myAttempt, Resource<RecognizeResponse> r) {
        if (myAttempt != attempt) return;
        ImageUtils.deleteQuietly(uploadFile);   // ảnh nén đã gửi xong: xóa
        uploadFile = null;
        call = null;
        loading.setValue(false);

        if (r.status == Resource.Status.ERROR) {
            error.setValue(r.error);            // giữ ảnh gốc để bấm "Thử lại"
            return;
        }
        RecognizeResponse body = r.data;
        if (body == null) {
            error.setValue(new ApiError(ApiError.Kind.UNKNOWN, 0, null, "Máy chủ trả dữ liệu rỗng. Vui lòng thử lại."));
            return;
        }
        if (!body.isFood) {
            clearSource();
            notFood.setValue(new Event<>(true));
        } else if (holdResult) {
            setPending(body);                   // giữ ảnh gốc để hiện dưới thẻ kết quả
        } else {
            clearSource();                      // đã có kết quả: xóa ảnh chụp tạm trên máy
            recognized.setValue(new Event<>(body));
        }
    }

    /** Nút Hủy trong lúc đang nhận diện. */
    public void cancel() {
        attempt++;
        if (call != null) call.cancel();
        call = null;
        ImageUtils.deleteQuietly(uploadFile);
        uploadFile = null;
        loading.setValue(false);
    }

    public void dismissError() {
        error.setValue(null);
    }

    /** Bỏ ảnh đang lỗi (bấm "Chụp lại" trên thẻ lỗi) để bật lại khung chụp. */
    public void discardSource() {
        error.setValue(null);
        clearSource();
    }

    // ---------- Thẻ kết quả ở khung chụp (Phần 1) ----------

    private void setPending(@Nullable RecognizeResponse r) {
        // Có món dùng chung: mặc định theo số người AI đoán, không đoán được thì 2 (người dùng chỉnh trên thẻ)
        if (r != null) setDiners(QuickSaveRule.hasShared(r) ? (r.dinersHint != null ? r.dinersHint : 2) : 1);
        state.set(KEY_RESULT, r != null ? ApiClient.GSON.toJson(r) : null);
        pending.setValue(r);
    }

    /** "Chụp lại" / đã mở màn chỉnh sửa: bỏ kết quả, xóa ảnh tạm, bật lại camera. */
    public void discardResult() {
        setPending(null);
        clearSource();
    }

    /** Lưu bữa một chạm. Chỉ khi mọi món có số liệu (QuickSaveRule); chặn bấm hai lần. */
    public void quickSave() {
        RecognizeResponse r = myShare();
        if (r == null || Boolean.TRUE.equals(saving.getValue()) || !QuickSaveRule.canQuickSave(r)) return;
        String mealType = state.get(KEY_MEAL_TYPE);
        saving.setValue(true);
        ServiceLocator.meals().createMeal(QuickSaveRule.build(r, mealType != null ? mealType
                : MealTypes.byHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)), System.currentTimeMillis()), res -> {
            saving.setValue(false);
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                saved.setValue(new Event<>(res.data));   // trước khi bỏ ảnh: màn hình còn ảnh để làm hiệu ứng
                setPending(null);
                clearSource();
                MealChanges.notifyChanged();    // trang chủ, nhật ký tải lại: tô calo dâng lên
            } else if (res.status == Resource.Status.ERROR) {
                message.setValue(new Event<>(res.error != null ? res.error.message : "lỗi không xác định"));
            }
        });
    }

    /** Hoàn tác bữa vừa lưu nhanh (trong 5 giây). */
    public void undo(long mealId) {
        ServiceLocator.meals().deleteMeal(mealId, r -> {
            if (r.status == Resource.Status.SUCCESS) {
                MealChanges.notifyChanged();
                undone.setValue(new Event<>(true));
            } else if (r.status == Resource.Status.ERROR && r.error != null) {
                message.setValue(new Event<>(r.error.message));
            }
        });
    }

    private void clearSource() {
        Uri old = state.get(KEY_SOURCE);
        if (old != null) deleteOwnFile(old);
        state.set(KEY_SOURCE, null);
    }

    // ---------- File tạm ----------

    private File captureDir() {
        return new File(getApplication().getCacheDir(), CAPTURE_DIR);
    }

    /** Chỉ xóa file do chính app tạo (Uri FileProvider), không đụng ảnh trong thư viện của người dùng. */
    private void deleteOwnFile(Uri uri) {
        String authority = getApplication().getPackageName() + ".fileprovider";
        if (authority.equals(uri.getAuthority()) && uri.getLastPathSegment() != null) {
            ImageUtils.deleteQuietly(new File(captureDir(), uri.getLastPathSegment()));
        }
    }

    private void cleanCaptureDir() {
        File[] files = captureDir().listFiles();
        if (files != null) for (File f : files) ImageUtils.deleteQuietly(f);
    }

    /** Màn hình đóng hẳn (không phải xoay): hủy request, xóa mọi ảnh tạm. */
    @Override
    protected void onCleared() {
        attempt++;
        if (call != null) call.cancel();
        io.shutdown();
        cleanCaptureDir();
    }
}
