package com.example.nutrisnap.admin;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.data.remote.admin.MfaRepository;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel;
import com.example.nutrisnap.viewmodel.admin.AdminMfaViewModel.Step;
import org.junit.*;
import java.util.*;
import static org.junit.Assert.*;

public class AdminMfaViewModelTest {
    @Rule public InstantTaskExecutorRule rule = new InstantTaskExecutorRule();

    /** Repository giả: trả kết quả theo hàng đợi đã chuẩn bị, ghi lại các lần gọi. */
    private static class FakeMfa extends MfaRepository {
        Resource<String> factor = Resource.success("f1");
        final Deque<Resource<Challenge>> challenges = new ArrayDeque<>();
        final Deque<Resource<TokenResponse>> verifies = new ArrayDeque<>();
        final List<String> calls = new ArrayList<>();
        int challengeCount;
        FakeMfa() { super(null, true); }
        @Override public void verifiedFactor(ApiCall.Listener<String> l) { calls.add("factor"); l.onResult(factor); }
        @Override public void challenge(String id, ApiCall.Listener<Challenge> l) {
            challengeCount++; calls.add("challenge");
            l.onResult(challenges.isEmpty() ? Resource.success(new Challenge("c" + challengeCount, 1000)) : challenges.poll());
        }
        @Override public void verify(String f, String c, String code, ApiCall.Listener<TokenResponse> l) {
            calls.add("verify:" + c + ":" + code); l.onResult(verifies.poll());
        }
    }

    private FakeMfa repo;
    private long now;
    private TokenResponse saved;
    private boolean saveAllowed;
    private AdminMfaViewModel vm;

    @Before public void setup() {
        repo = new FakeMfa(); now = 100; saved = null; saveAllowed = true;
        vm = new AdminMfaViewModel(repo, (t, g) -> { if (saveAllowed) saved = t; return saveAllowed; }, () -> now, 7);
    }
    private static TokenResponse token() { TokenResponse t = new TokenResponse(); t.accessToken = "aal2"; t.refreshToken = "r"; return t; }
    private static ApiError err(String code, int status) { return new ApiError(ApiError.Kind.HTTP, status, code, "msg-" + code); }

    @Test public void successSavesAal2SessionThroughSessionManager() {
        vm.start();
        assertEquals(Step.READY, vm.state().getValue().step);
        repo.verifies.add(Resource.success(token()));
        vm.verify("123456");
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
        assertSame("aal2", saved.accessToken);
        assertEquals(Arrays.asList("factor", "challenge", "verify:c1:123456"), repo.calls);
    }

    @Test public void wrongCodeShowsMessageAndNextAttemptUsesNewChallenge() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CODE_INVALID, 422)));
        vm.verify("111111");
        AdminMfaViewModel.State s = vm.state().getValue();
        assertEquals(Step.READY, s.step);
        assertFalse(s.fatal);
        assertEquals("msg-" + MfaRepository.CODE_INVALID, s.message);
        assertNull(saved);
        repo.verifies.add(Resource.success(token()));
        vm.verify("222222");
        assertEquals("verify:c2:222222", repo.calls.get(repo.calls.size() - 1));
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
    }

    @Test public void serverExpiredChallengeIsRecreatedOnceAndRetriedWithSameCode() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        repo.verifies.add(Resource.success(token()));
        vm.verify("333333");
        assertEquals(Arrays.asList("factor", "challenge", "verify:c1:333333", "challenge", "verify:c2:333333"), repo.calls);
        assertEquals(Step.VERIFIED, vm.state().getValue().step);
    }

    @Test public void expiredTwiceStopsWithoutLooping() {
        vm.start();
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        repo.verifies.add(Resource.error(err(MfaRepository.CHALLENGE_EXPIRED, 422)));
        vm.verify("333333");
        assertEquals(2, repo.calls.stream().filter(c -> c.startsWith("verify")).count());
        assertEquals(Step.READY, vm.state().getValue().step);
    }

    @Test public void locallyExpiredChallengeIsReplacedBeforeVerify() {
        vm.start();
        now = 999;   // còn < 5 giây trước expires_at=1000
        repo.verifies.add(Resource.success(token()));
        vm.verify("444444");
        assertEquals("verify:c2:444444", repo.calls.get(repo.calls.size() - 1));
    }

    @Test public void resendCreatesNewChallenge() {
        vm.start();
        vm.resend();
        assertEquals(2, repo.challengeCount);
        assertEquals(Step.READY, vm.state().getValue().step);
        assertNotNull(vm.state().getValue().message);
    }

    @Test public void invalidFormatDoesNotCallServer() {
        vm.start();
        int before = repo.calls.size();
        vm.verify("12ab");
        vm.verify("1234567");
        assertEquals(before, repo.calls.size());
        assertEquals(Step.READY, vm.state().getValue().step);
    }

    @Test public void notEnrolledIsFatalAndPointsToScript() {
        repo.factor = Resource.error(err(MfaRepository.NOT_ENROLLED, 0));
        vm.start();
        assertEquals(Step.BLOCKED, vm.state().getValue().step);
        assertTrue(vm.state().getValue().fatal);
        assertFalse(vm.state().getValue().relogin);
    }

    @Test public void sessionEndedDuringVerifyIsNotRevived() {
        vm.start();
        saveAllowed = false;   // SessionManager từ chối: người dùng đã đăng xuất
        repo.verifies.add(Resource.success(token()));
        vm.verify("555555");
        assertEquals(Step.BLOCKED, vm.state().getValue().step);
        assertTrue(vm.state().getValue().relogin);
        assertNull(saved);
    }

    @Test public void expiredAuthTokenAsksForLogin() {
        vm.start();
        repo.verifies.add(Resource.error(err("SESSION_EXPIRED", 401)));
        vm.verify("666666");
        assertTrue(vm.state().getValue().relogin);
    }

    @Test public void supabaseErrorsMapToStableCodes() throws Exception {
        java.lang.reflect.Method map = MfaRepository.class.getDeclaredMethod("map", int.class, String.class);
        map.setAccessible(true);
        assertEquals(MfaRepository.CODE_INVALID, ((ApiError) map.invoke(null, 422, "mfa_verification_failed")).code);
        assertEquals(MfaRepository.CHALLENGE_EXPIRED, ((ApiError) map.invoke(null, 422, "mfa_challenge_expired")).code);
        assertEquals(MfaRepository.NOT_ENROLLED, ((ApiError) map.invoke(null, 404, "mfa_factor_not_found")).code);
        assertEquals("RATE_LIMITED", ((ApiError) map.invoke(null, 429, null)).code);
        assertEquals(401, ((ApiError) map.invoke(null, 403, "bad_jwt")).httpStatus);
    }

    @Test public void notConfiguredBuildBlocksWithoutNetwork() {
        MfaRepository unconfigured = new MfaRepository(null, false);
        List<Resource<String>> out = new ArrayList<>();
        unconfigured.verifiedFactor(out::add);
        assertEquals(MfaRepository.NOT_CONFIGURED, out.get(0).error.code);
    }
}
