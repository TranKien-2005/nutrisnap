package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.*;

/**
 * Nâng phiên admin lên aal2 bằng mã TOTP.
 * - Mã sai: bỏ challenge cũ, lần nhập sau tự tạo challenge mới.
 * - Challenge hết hạn (theo đồng hồ server hoặc server báo): tạo lại rồi xác minh tiếp với cùng mã.
 * - Thành công: lưu token aal2 qua SessionManager (không lưu nếu người dùng đã đăng xuất giữa chừng).
 * Mã TOTP không được giữ trong state/Bundle.
 */
public class AdminMfaViewModel extends ViewModel {
    public enum Step { LOADING, READY, VERIFYING, VERIFIED, BLOCKED }

    public static final class State {
        public final Step step; public final String message; public final boolean fatal;
        /** true: phiên đăng nhập không còn dùng được, màn hình phải đưa về đăng nhập. */
        public final boolean relogin;
        /** true: message là thông báo bình thường (vd. đã tạo phiên mới), không phải lỗi. */
        public final boolean notice;
        State(Step step, String message, boolean fatal) { this(step, message, fatal, false); }
        State(Step step, String message, boolean fatal, boolean relogin) { this(step, message, fatal, relogin, false); }
        State(Step step, String message, boolean fatal, boolean relogin, boolean notice) {
            this.step = step; this.message = message; this.fatal = fatal; this.relogin = relogin; this.notice = notice;
        }
    }

    /** Lưu token aal2; trả false nếu phiên đã đổi (đăng xuất/đăng nhập khác) trong lúc chờ. */
    public interface SessionSaver { boolean save(TokenResponse t, long generation); }
    public interface Clock { long nowSeconds(); }

    private final MfaRepository repo;
    private final SessionSaver saver;
    private final Clock clock;
    private final long generation;
    private final MutableLiveData<State> state = new MutableLiveData<>();
    private String factorId;
    private MfaRepository.Challenge challenge;
    private boolean retriedExpired;

    public AdminMfaViewModel() {
        this(ServiceLocator.mfa(), (t, g) -> ServiceLocator.session().saveRefreshedSession(t, g),
                () -> System.currentTimeMillis() / 1000, ServiceLocator.session().generation());
    }
    public AdminMfaViewModel(MfaRepository repo, SessionSaver saver, Clock clock, long generation) {
        this.repo = repo; this.saver = saver; this.clock = clock; this.generation = generation;
    }
    public LiveData<State> state() { return state; }

    public void start() {
        if (state.getValue() != null && state.getValue().step != Step.BLOCKED) return;   // giữ khi xoay màn hình
        state.setValue(new State(Step.LOADING, null, false));
        repo.verifiedFactor(r -> {
            if (r.error != null) { fail(r.error); return; }
            factorId = r.data;
            newChallenge(null);
        });
    }

    /** Người dùng bấm "Lấy mã mới": tạo challenge mới. */
    public void resend() {
        if (factorId == null) { start(); return; }
        state.setValue(new State(Step.LOADING, null, false));
        newChallenge("Đã tạo phiên xác thực mới. Nhập mã đang hiển thị trong ứng dụng.");
    }

    public void verify(String code) {
        String c = code == null ? "" : code.trim();
        if (!c.matches("\\d{6}")) { state.setValue(new State(Step.READY, "Mã gồm đúng 6 chữ số.", false)); return; }
        if (factorId == null) { start(); return; }
        state.setValue(new State(Step.VERIFYING, null, false));
        retriedExpired = false;
        if (challenge == null || clock.nowSeconds() >= challenge.expiresAt - 5) {
            repo.challenge(factorId, r -> {
                if (r.error != null) { fail(r.error); return; }
                challenge = r.data; send(c);
            });
        } else send(c);
    }

    private void send(String code) {
        repo.verify(factorId, challenge.id, code, r -> {
            if (r.error == null && r.data != null && r.data.accessToken != null) {
                challenge = null;
                if (saver.save(r.data, generation)) state.setValue(new State(Step.VERIFIED, null, false));
                else state.setValue(new State(Step.BLOCKED, "Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.", true, true));
                return;
            }
            ApiError e = r.error;
            if (e != null && e.is(MfaRepository.CHALLENGE_EXPIRED) && !retriedExpired) {
                retriedExpired = true;   // tạo lại một lần rồi gửi lại cùng mã (mã TOTP còn hiệu lực ~30 giây)
                repo.challenge(factorId, cr -> {
                    if (cr.error != null) { fail(cr.error); return; }
                    challenge = cr.data; send(code);
                });
                return;
            }
            challenge = null;   // mã sai hoặc lỗi khác: lần sau dùng challenge mới
            if (e != null) fail(e);
            else state.setValue(new State(Step.READY, "Không xác thực được, vui lòng thử lại.", false));
        });
    }

    private void newChallenge(String okMessage) {
        repo.challenge(factorId, r -> {
            if (r.error != null) { fail(r.error); return; }
            challenge = r.data;
            state.setValue(new State(Step.READY, okMessage, false, false, okMessage != null));
        });
    }

    private void fail(ApiError e) {
        boolean relogin = e.httpStatus == 401;
        boolean fatal = relogin || e.is(MfaRepository.NOT_ENROLLED) || e.is(MfaRepository.NOT_CONFIGURED);
        state.setValue(new State(fatal ? Step.BLOCKED : Step.READY, e.message, fatal, relogin));
    }
}
