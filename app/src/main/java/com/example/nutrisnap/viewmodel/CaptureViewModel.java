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
import com.example.nutrisnap.data.model.MealModels.RecognizeResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.Event;
import com.example.nutrisnap.utils.ImageUtils;
import com.example.nutrisnap.utils.MealTypes;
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
 */
public class CaptureViewModel extends AndroidViewModel {

    private static final String KEY_PENDING = "pending_camera_uri";
    private static final String KEY_SOURCE = "source_uri";
    private static final String KEY_MEAL_TYPE = "meal_type";
    private static final String CAPTURE_DIR = "captures";   // khớp res/xml/file_paths.xml

    private final SavedStateHandle state;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final MutableLiveData<Boolean> loading = new MutableLiveData<>(false);
    private final MutableLiveData<ApiError> error = new MutableLiveData<>();
    private final MutableLiveData<Event<RecognizeResponse>> recognized = new MutableLiveData<>();
    private final MutableLiveData<Event<Boolean>> notFood = new MutableLiveData<>();

    @Nullable private Call<RecognizeResponse> call;
    @Nullable private File uploadFile;
    private int attempt = 0;   // tăng mỗi lần gửi / hủy: kết quả của lần cũ bị bỏ qua

    public CaptureViewModel(@NonNull Application app, @NonNull SavedStateHandle state) {
        super(app);
        this.state = state;
        if (!state.contains(KEY_MEAL_TYPE)) {
            state.set(KEY_MEAL_TYPE, MealTypes.byHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)));
        }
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
                call = ServiceLocator.meals().recognize(prepared, mealType, r -> onResult(myAttempt, r));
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
        clearSource();                          // đã có kết quả: xóa ảnh chụp tạm trên máy
        if (!body.isFood) {
            notFood.setValue(new Event<>(true));
        } else {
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
