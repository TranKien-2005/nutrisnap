package com.example.nutrisnap.ui.main;

import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.LayoutInflater;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.R;
import com.example.nutrisnap.ui.common.UiMotion;
import com.example.nutrisnap.ui.settings.NotificationsActivity;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.example.nutrisnap.data.BodyChanges;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.StatsModels;
import com.example.nutrisnap.data.model.MealModels.DailyStats;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.ui.common.SlowServerNotice;
import com.example.nutrisnap.ui.diary.MealAdapter;
import com.example.nutrisnap.ui.diary.MealDetailSheet;
import com.example.nutrisnap.ui.stats.WaterActivity;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.HomeInsight;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.utils.StreakRule;
import com.example.nutrisnap.utils.HomeNotice;
import com.example.nutrisnap.viewmodel.AccountViewModel;
import com.example.nutrisnap.viewmodel.HomeViewModel;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.example.nutrisnap.viewmodel.ProfileViewModel;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

/**
 * Trang chủ "Hôm nay" (U11). Số liệu lấy NGUYÊN từ GET /stats/daily (backend cộng); app chỉ hiển thị.
 * Tự tải lại khi có bữa ăn mới / sửa / xóa (MealChanges) hoặc khi kéo để làm mới.
 */
public class HomeFragment extends Fragment {

    @Nullable private ValueAnimator countAnimator;
    private float shownBig;

    private static final Locale VI = new Locale("vi", "VN");
    private static final int UNDO_MS = 5000;
    private HomeViewModel vm;
    private AccountViewModel accountVm;
    private static final int STREAK_WINDOW_DAYS = 365;     // giới hạn của GET /stats/range
    private static final int NOTICE_SHOW_MS = 4500;
    private int noticeOpens = -1;
    private int noticeShownFor = -1;
    @Nullable private boolean[] pastAchieved;
    @Nullable private StreakRule lastStreak;
    @Nullable private Runnable hideNoticeTask;
    @Nullable private String displayName;
    private boolean noticeIsGreeting;
    private ProfileViewModel profileVm;
    private MealAdapter adapter;
    @Nullable private ColorStateList defaultBigColor;   // màu chữ số lớn ban đầu (để trả lại khi hết vượt)

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        view.findViewById(R.id.btnHomeAi).setOnClickListener(v -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)));
        view.findViewById(R.id.btnHomeNotifications).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), NotificationsActivity.class)));
        vm = new ViewModelProvider(this).get(HomeViewModel.class);
        profileVm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        TextView greeting = view.findViewById(R.id.tvHomeGreeting);
        greeting.setText(noticeGreeting());
        ((TextView) view.findViewById(R.id.tvToday)).setText(DateUtils.weekdayLabel(DateUtils.today()));

        SwipeRefreshLayout swipe = view.findViewById(R.id.swipeHome);
        defaultBigColor = ((TextView) view.findViewById(R.id.tvKcalRemaining)).getTextColors();
        view.findViewById(R.id.btnEmptySnap).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.meal.CaptureActivity.class)));
        view.findViewById(R.id.layoutStreak).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.settings.BadgesActivity.class)));
        accountVm = new ViewModelProvider(this).get(AccountViewModel.class);
        accountVm.streak().observe(getViewLifecycleOwner(), r -> renderHeader());
        accountVm.notifications().observe(getViewLifecycleOwner(), r -> renderHeader());
        View content = view.findViewById(R.id.layoutHomeContent);
        View loading = view.findViewById(R.id.layoutHomeLoading);
        View errorCard = view.findViewById(R.id.cardHomeError);
        TextView tvError = view.findViewById(R.id.tvHomeError);
        SlowServerNotice slow = new SlowServerNotice(view.findViewById(R.id.tvHomeSlow));

        adapter = new MealAdapter(false, meal -> MealDetailSheet.newInstance(meal)
                .show(getParentFragmentManager(), MealDetailSheet.TAG));
        ((RecyclerView) view.findViewById(R.id.rvTodayMeals)).setAdapter(adapter);

        view.findViewById(R.id.btnSupport).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.support.SupportActivity.class)));
        view.findViewById(R.id.btnOpenDiary).setOnClickListener(v -> {
            if (requireActivity() instanceof MainShellActivity) ((MainShellActivity) requireActivity()).openDiary();
        });
        view.findViewById(R.id.btnHomeRetry).setOnClickListener(v -> vm.refresh());
        view.findViewById(R.id.btnWater200).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            vm.addWater(200);
        });
        view.findViewById(R.id.btnWater500).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            vm.addWater(500);
        });
        view.findViewById(R.id.cardWater).setOnClickListener(v -> startActivity(new Intent(requireContext(), WaterActivity.class)));
        vm.waterDisplay().observe(getViewLifecycleOwner(), ml -> renderWater(view));
        vm.waterAdded().observe(getViewLifecycleOwner(), e -> {
            HomeViewModel.WaterAdded a = e.getIfNotHandled();
            if (a == null) return;
            Snackbar.make(view, getString(R.string.water_added, a.ml), UNDO_MS)    // 5 giây: đủ thời gian bấm Hoàn tác
                    .setAction(R.string.action_undo, b -> vm.undoWater(a.logId, a.ml))
                    .setAnchorView(requireActivity().findViewById(R.id.fabSnap)).show();
        });
        vm.message().observe(getViewLifecycleOwner(), e -> {
            String m = e.getIfNotHandled();
            if (m != null) Snackbar.make(view, m, Snackbar.LENGTH_LONG).show();
        });
        swipe.setOnRefreshListener(() -> {
            vm.refresh();
            profileVm.load();
        });

        profileVm.me().observe(getViewLifecycleOwner(), r -> {
            if (r != null && r.data != null) {
                renderGreeting(view, r.data);
                greeting.setText(noticeGreeting());
            }
        });

        vm.state().observe(getViewLifecycleOwner(), r -> {
            if (r == null) return;
            boolean hasData = r.data != null;
            // Lần đầu (chưa có dữ liệu): vòng xoay giữa màn hình; tải lại: biểu tượng kéo để làm mới
            loading.setVisibility(r.isLoading() && !hasData ? View.VISIBLE : View.GONE);
            slow.setLoading(r.isLoading() && !hasData);
            swipe.setRefreshing(r.isLoading() && hasData);
            content.setVisibility(hasData ? View.VISIBLE : View.GONE);
            errorCard.setVisibility(r.status == Resource.Status.ERROR && !hasData ? View.VISIBLE : View.GONE);
            if (r.status == Resource.Status.ERROR && r.error != null) {
                tvError.setText(r.error.message);
                if (hasData) Snackbar.make(view, r.error.message, Snackbar.LENGTH_LONG).show();   // giữ số cũ, báo lỗi nhỏ
            }
            if (hasData) render(view, r.data);
        });

        // Có bữa ăn được thêm / sửa / xóa ở bất kỳ màn hình nào -> tải lại (chỉ khi tab đang hiện)
        MealChanges.version().observe(getViewLifecycleOwner(), v -> {
            if (!isHidden()) vm.refreshIfStale();
        });
        BodyChanges.version().observe(getViewLifecycleOwner(), v -> {
            if (!isHidden()) vm.refreshIfStale();
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) {
            vm.refreshIfStale();      // sang ngày mới / quay lại từ màn khác
            profileVm.load();
            accountVm.loadStreak();
            accountVm.loadNotifications();
            int opens = HomeNotice.opens(requireContext());
            if (opens != noticeOpens) {      // lần mở app mới: chuẩn bị thông báo, lấy số mới (có thể đã ghi ở thiết bị khác)
                if (noticeOpens != -1) vm.refresh();
                noticeOpens = opens;
            }
            loadStreakDays();
            renderHeader();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden && getView() != null) {
            View card = getView().findViewById(R.id.cardHomeNotice);
            if (hideNoticeTask != null) card.removeCallbacks(hideNoticeTask);
            hideNoticeTask = null;
            card.animate().cancel();
            card.setVisibility(View.GONE);
        }
        if (!hidden) vm.refreshIfStale();   // chuyển lại tab: chỉ gọi mạng nếu dữ liệu đã cũ
    }

    private static int promptOf(int hour) {
        if (hour >= 5 && hour < 11) return R.string.prompt_morning;
        if (hour >= 11 && hour < 13) return R.string.prompt_noon;
        if (hour >= 13 && hour < 18) return R.string.prompt_afternoon;
        return R.string.prompt_evening;
    }

    private void renderGreeting(View v, MeResponse me) {
        displayName = me.profile != null && me.profile.displayName != null && !me.profile.displayName.trim().isEmpty()
                ? me.profile.displayName.trim() : null;
        // Thẻ có thể đã hiện trước khi hồ sơ tải xong: điền tên vào lời chào đang hiển thị
        if (noticeIsGreeting) ((TextView) v.findViewById(R.id.tvNoticeTitle)).setText(noticeGreeting());
    }

    private void render(View v, HomeViewModel.HomeData data) {
        DailyStats s = data.stats;
        int hour = ZonedDateTime.now(DateUtils.VN).getHour();
        ((TextView) v.findViewById(R.id.tvToday)).setText(DateUtils.weekdayLabel(data.date));
        ((TextView) v.findViewById(R.id.tvEmptyMeals)).setText(promptOf(hour));
        int overColor = ContextCompat.getColor(requireContext(), R.color.status_over);

        TextView tvBig = v.findViewById(R.id.tvKcalRemaining);
        TextView tvBigLabel = v.findViewById(R.id.tvKcalRemainingLabel);
        TextView tvOver = v.findViewById(R.id.tvOverBadge);
        LinearProgressIndicator progress = v.findViewById(R.id.heroProgress);
        View pill = v.findViewById(R.id.layoutKcalPill);
        ((TextView) v.findViewById(R.id.tvKcalEaten)).setText(fmt(s.consumed.kcal));

        if (s.goal == null) {
            if (defaultBigColor != null) tvBig.setTextColor(defaultBigColor);
            ((TextView) v.findViewById(R.id.tvKcalTarget)).setText(R.string.no_goal);
            countTo(tvBig, s.consumed.kcal, "");
            tvBigLabel.setText(R.string.label_kcal_eaten_short);
            progress.setVisibility(View.GONE);
            tvOver.setVisibility(View.GONE);
            pill.setVisibility(View.VISIBLE);
        } else {
            String goalText = getString(R.string.kcal_value, fmt(s.goal.kcal));
            ((TextView) v.findViewById(R.id.tvKcalTarget)).setText(goalText);
            progress.setVisibility(View.VISIBLE);
            progress.setIndicatorColor(ContextCompat.getColor(requireContext(),
                    s.isOverKcal ? R.color.hero_over : R.color.hero_progress));
            int percent = s.kcalPercent == null ? 0 : (int) Math.round(s.kcalPercent);
            progress.setProgressCompat(Math.max(0, Math.min(100, percent)), UiMotion.isEnabled(requireContext()));
            if (s.isOverKcal) {
                // Vượt: dùng nhãn riêng bên cạnh màu cảnh báo.
                tvBig.setTextColor(ContextCompat.getColor(requireContext(), R.color.hero_over));
                countTo(tvBig, s.over.kcal, "+");
                tvBigLabel.setText(R.string.home_kcal_over);
                tvOver.setVisibility(View.VISIBLE);
                pill.setVisibility(View.GONE);
            } else {
                if (defaultBigColor != null) tvBig.setTextColor(defaultBigColor);
                countTo(tvBig, s.remaining.kcal, "");
                tvBigLabel.setText(R.string.home_kcal_left);
                tvOver.setVisibility(View.GONE);
                pill.setVisibility(View.VISIBLE);
            }
        }

        setMacro(v, R.id.tvProtein, R.id.tvProteinGoal, R.id.tvProteinOver, R.id.barProtein, s.consumed.protein,
                s.goal != null ? s.goal.protein : null, R.color.macro_protein, R.color.ns_on_surface_variant);
        setMacro(v, R.id.tvCarb, R.id.tvCarbGoal, R.id.tvCarbOver, R.id.barCarb, s.consumed.carb,
                s.goal != null ? s.goal.carb : null, R.color.macro_carb, R.color.hint_warm);
        setMacro(v, R.id.tvFat, R.id.tvFatGoal, R.id.tvFatOver, R.id.barFat, s.consumed.fat,
                s.goal != null ? s.goal.fat : null, R.color.macro_fat, R.color.hint_warm);

        renderWater(v);

        List<MealOut> meals = data.meals;
        adapter.submit(meals, getResources().getStringArray(R.array.meal_types));
        v.findViewById(R.id.layoutEmptyMeals).setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
        renderHeader();
        v.findViewById(R.id.rvTodayMeals).setVisibility(data.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** Lấy từng ngày từ backend để tính chuỗi 70–105%; hôm nay lấy từ số mới nhất của trang chủ. */
    private void loadStreakDays() {
        LocalDate today = DateUtils.today();
        ServiceLocator.stats().range(DateUtils.toApi(today.minusDays(STREAK_WINDOW_DAYS)), DateUtils.toApi(today.minusDays(1)), r -> {
            if (r.status != Resource.Status.SUCCESS || r.data == null || r.data.days == null) return;
            boolean[] past = new boolean[r.data.days.size()];
            for (int i = 0; i < past.length; i++) {
                StatsModels.DayStat d = r.data.days.get(i);
                past[i] = d.goal != null && StreakRule.achieved(d.logged, d.kcal, d.goal.kcal);
            }
            pastAchieved = past;
            renderHeader();
        });
    }

    /** Đầu trang: chuỗi, sợi xích 7 ngày, gợi ý mốc kế tiếp. Vừa đạt hôm nay thì ăn mừng một lần. */
    private void renderHeader() {
        View v = getView();
        Resource<HomeViewModel.HomeData> home = vm.state().getValue();
        if (v == null || home == null || home.data == null || pastAchieved == null) return;
        DailyStats s = home.data.stats;
        double goalKcal = s.goal != null ? s.goal.kcal : 0;
        StreakRule rule = StreakRule.of(pastAchieved, s.mealCount > 0, s.consumed.kcal, goalKcal);

        TextView label = v.findViewById(R.id.tvHomeStreak);
        label.setText(rule.streak > 0 ? streakTitle(rule.streak) : getString(R.string.home_streak_zero));
        StreakChainView chain = v.findViewById(R.id.streakDots);
        chain.setDays(rule.dots);
        StreakFlameView flame = v.findViewById(R.id.ivStreakFlame);
        flame.setStreak(rule.streak);

        TextView hint = v.findViewById(R.id.tvStreakHint);
        hint.setTextColor(ContextCompat.getColor(requireContext(), rule.todayOver ? R.color.hint_warm : R.color.ns_on_surface_variant));
        if (s.goal == null) hint.setText(R.string.streak_hint_nogoal);
        else if (rule.todayOver) hint.setText(R.string.streak_hint_over);
        else if (rule.streak == 0) hint.setText(R.string.streak_hint_start);
        else {
            int next = StreakRule.nextMilestone(rule.streak);
            hint.setText(getString(R.string.streak_hint_next, next - rule.streak, next));
        }
        v.findViewById(R.id.layoutStreak).setVisibility(View.VISIBLE);

        if (lastStreak != null && !lastStreak.todayAchieved && rule.todayAchieved) {   // vừa chạm 70% mục tiêu
            chain.celebrateToday();
            flame.pop();
            label.setScaleX(1.12f);
            label.setScaleY(1.12f);
            label.animate().scaleX(1f).scaleY(1f).setDuration(350).start();
            flame.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        }
        lastStreak = rule;
        // Chỉ báo khi đã có số mới của lần mở này, tránh thẻ nói một đằng còn đầu trang một nẻo
        if (home.status == Resource.Status.SUCCESS) showOpenNotice(s, rule);
    }

    /** "Chuỗi 2 ngày": chữ số to hơn, màu cam đậm. */
    private CharSequence streakTitle(int days) {
        String text = getString(R.string.home_streak_count, days);
        String number = String.valueOf(days);
        int at = text.indexOf(number);
        SpannableString title = new SpannableString(text);
        title.setSpan(new RelativeSizeSpan(1.45f), at, at + number.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        title.setSpan(new ForegroundColorSpan(ContextCompat.getColor(requireContext(), R.color.hint_warm)), at, at + number.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return title;
    }

    /** Mỗi lần mở app: thẻ thông báo trượt xuống phủ lên đầu trang rồi tự trượt lên. Chờ đủ dữ liệu để nội dung đúng. */
    private void showOpenNotice(DailyStats s, StreakRule rule) {
        View v = getView();
        Resource<JsonObject> badges = accountVm.streak().getValue();
        Resource<JsonObject> inbox = accountVm.notifications().getValue();
        if (v == null || isHidden() || noticeShownFor == noticeOpens || noticeOpens == -1) return;
        if (badges == null || inbox == null || (badges.isLoading() && badges.data == null) || (inbox.isLoading() && inbox.data == null)) return;
        HomeNotice notice = HomeNotice.pick(notices(s, rule, badges.data, inbox.data), noticeOpens, null);
        if (notice == null) return;
        noticeShownFor = noticeOpens;
        noticeIsGreeting = notice.action != HomeNotice.Action.NOTIFICATIONS;
        ((TextView) v.findViewById(R.id.tvNoticeTitle)).setText(noticeIsGreeting ? noticeGreeting() : getString(R.string.notifications_title));
        ((TextView) v.findViewById(R.id.tvHomeNotice)).setText(notice.text);
        View card = v.findViewById(R.id.cardHomeNotice);
        card.setOnClickListener(b -> {
            hideNotice(card);
            if (notice.action != HomeNotice.Action.NONE) openNotice(notice.action);
        });
        card.setVisibility(View.INVISIBLE);
        card.post(() -> {
            if (!isAdded()) return;      // màn hình đã bị tạo lại trong lúc chờ
            card.setTranslationY(-noticeTravel(card));
            card.setVisibility(View.VISIBLE);
            card.animate().translationY(0f).setDuration(380).setInterpolator(new DecelerateInterpolator()).start();
            hideNoticeTask = () -> hideNotice(card);
            card.postDelayed(hideNoticeTask, noticeTimeoutMs());
        });
    }

    /** Người dùng trình đọc màn hình cần lâu hơn: theo khuyến nghị của hệ thống (Android 10+). */
    private int noticeTimeoutMs() {
        android.view.accessibility.AccessibilityManager am = (android.view.accessibility.AccessibilityManager)
                requireContext().getSystemService(android.content.Context.ACCESSIBILITY_SERVICE);
        if (android.os.Build.VERSION.SDK_INT >= 29 && am != null) {
            return am.getRecommendedTimeoutMillis(NOTICE_SHOW_MS, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
        }
        return NOTICE_SHOW_MS;
    }

    /** Quãng trượt để thẻ ra hẳn khỏi màn hình. Lấy theo view vì hẹn giờ có thể chạy sau khi fragment đã rời activity. */
    private static float noticeTravel(View card) {
        return card.getHeight() + 24 * card.getResources().getDisplayMetrics().density;
    }

    private void hideNotice(View card) {
        if (hideNoticeTask != null) card.removeCallbacks(hideNoticeTask);
        hideNoticeTask = null;
        if (card.getVisibility() != View.VISIBLE) return;
        card.animate().translationY(-noticeTravel(card)).setDuration(280)
                .withEndAction(() -> card.setVisibility(View.GONE)).start();
    }

    private static int greetingOf(int hour) {
        if (hour >= 5 && hour < 11) return R.string.greeting_morning;
        if (hour >= 11 && hour < 13) return R.string.greeting_noon;
        if (hour >= 13 && hour < 18) return R.string.greeting_afternoon;
        return R.string.greeting_evening;
    }

    private static int namedGreetingOf(int hour) {
        if (hour >= 5 && hour < 11) return R.string.greeting_morning_named;
        if (hour >= 11 && hour < 13) return R.string.greeting_noon_named;
        if (hour >= 13 && hour < 18) return R.string.greeting_afternoon_named;
        return R.string.greeting_evening_named;
    }

    /** Lời chào theo giờ, kèm tên nếu hồ sơ có tên. */
    private String noticeGreeting() {
        int hour = ZonedDateTime.now(DateUtils.VN).getHour();
        return displayName != null ? getString(namedGreetingOf(hour), displayName) : getString(greetingOf(hour));
    }

    /** Các thông báo đúng với hiện tại; mỗi lần mở app hiện một mục (thứ tự xoay vòng). */
    private List<HomeNotice> notices(DailyStats s, StreakRule rule, @Nullable JsonObject badges, @Nullable JsonObject inbox) {
        List<HomeNotice> items = new ArrayList<>();
        if (inbox != null && inbox.has("items")) {
            for (JsonElement e : inbox.getAsJsonArray("items")) {
                JsonObject n = e.getAsJsonObject();
                if (n.get("read_at").isJsonNull()) {
                    items.add(new HomeNotice("inbox", n.get("title").getAsString(), HomeNotice.Action.NOTIFICATIONS, true));
                    break;
                }
            }
        }
        int hour = ZonedDateTime.now(DateUtils.VN).getHour();
        if (s.goal != null && !rule.todayOver) {
            if (rule.todayAchieved) {
                items.add(new HomeNotice("streak", getString(R.string.notice_streak_ok, rule.streak), HomeNotice.Action.NONE, false));
            } else {
                double need = s.goal.kcal * StreakRule.MIN_PERCENT / 100 - s.consumed.kcal;
                items.add(new HomeNotice("streak", getString(R.string.notice_streak_need, fmt(Math.ceil(need))), HomeNotice.Action.CAPTURE, rule.streak > 0 && hour >= 18));
            }
            if (s.kcalPercent != null && s.kcalPercent > 0 && s.remaining != null) {
                int meal = hour >= 21 ? R.string.notice_meal_today : hour >= 14 ? R.string.notice_meal_dinner : R.string.notice_meal_rest;
                items.add(new HomeNotice("progress", getString(R.string.notice_progress, (int) Math.round(s.kcalPercent), fmt(s.remaining.kcal), getString(meal)), HomeNotice.Action.NONE, false));
            }
        }
        if (s.mealCount > 0) items.add(new HomeNotice("insight", HomeInsight.build(s, hour), HomeNotice.Action.NONE, false));
        Integer goal = s.goal != null ? s.goal.waterMl : null;
        if (goal != null && goal > 0) {
            Integer shown = vm.waterDisplay().getValue();
            int total = shown != null ? shown : s.waterMl;
            items.add(total >= goal
                    ? new HomeNotice("water", getString(R.string.notice_water_done), HomeNotice.Action.NONE, false)
                    : new HomeNotice("water", getString(R.string.notice_water_left, fmt(goal - total)), HomeNotice.Action.WATER, false));
        }
        if (badges != null && badges.has("badges")) {
            int logged = badges.has("current_streak") ? badges.get("current_streak").getAsInt() : 0;
            for (JsonElement e : badges.getAsJsonArray("badges")) {
                JsonObject b = e.getAsJsonObject();
                String id = b.get("id").getAsString();
                int progress = b.get("progress").getAsInt(), target = b.get("target").getAsInt();
                // Thành tích ghi liên tiếp tính theo chuỗi dài nhất: chỉ nhắc khi đang đi đúng hướng
                if (b.get("earned").getAsBoolean() || progress <= 0 || (id.startsWith("streak") && logged < progress)) continue;
                items.add(new HomeNotice("badge", getString(R.string.notice_badge_near, target - progress,
                        getString(com.example.nutrisnap.ui.settings.BadgesActivity.title(id))), HomeNotice.Action.BADGES, false));
                break;
            }
        }
        return items;
    }

    private void openNotice(HomeNotice.Action action) {
        Class<?> screen;
        switch (action) {
            case NOTIFICATIONS: screen = com.example.nutrisnap.ui.settings.NotificationsActivity.class; break;
            case CAPTURE: screen = com.example.nutrisnap.ui.meal.CaptureActivity.class; break;
            case WATER: screen = WaterActivity.class; break;
            default: screen = com.example.nutrisnap.ui.settings.BadgesActivity.class; break;
        }
        startActivity(new Intent(requireContext(), screen));
    }

    /** Nước: tổng hiển thị = số backend + phần đang chờ (cập nhật lạc quan). */
    private void renderWater(View v) {
        Resource<HomeViewModel.HomeData> r = vm.state().getValue();
        if (r == null || r.data == null) return;
        Integer shown = vm.waterDisplay().getValue();
        int total = shown != null ? shown : r.data.stats.waterMl;
        Integer goal = r.data.stats.goal != null ? r.data.stats.goal.waterMl : null;
        ((TextView) v.findViewById(R.id.tvWater)).setText(goal != null
                ? getString(R.string.water_progress, fmt(total), fmt(goal)) : getString(R.string.water_only, fmt(total)));
        ((WaterGlassView) v.findViewById(R.id.glassWater)).setWater(total, goal);
        TextView hint = v.findViewById(R.id.tvWaterHint);
        hint.setVisibility(goal != null && goal > 0 ? View.VISIBLE : View.GONE);
        if (goal != null && goal > 0) {
            hint.setText(total > goal ? getString(R.string.water_hint_over, fmt(total - goal))
                    : total == goal ? getString(R.string.water_hint_done) : getString(R.string.water_hint_left, fmt(goal - total)));
        }
    }

    /** Số đã ghi, mục tiêu và nhãn khi vượt. */
    private void setMacro(View v, int textId, int goalId, int overId, int barId, double eaten, @Nullable Double target,
                          int colorRes, int overColorRes) {
        ((TextView) v.findViewById(textId)).setText(
                getString(R.string.macro_value_eaten, (int) Math.round(eaten)));
        TextView goal = v.findViewById(goalId);
        TextView over = v.findViewById(overId);
        LinearProgressIndicator bar = v.findViewById(barId);
        bar.setIndicatorColor(ContextCompat.getColor(requireContext(), colorRes));
        if (target == null || target <= 0) {
            goal.setVisibility(View.GONE);
            over.setVisibility(View.GONE);
            bar.setVisibility(View.GONE);
            return;
        }
        goal.setVisibility(View.VISIBLE);
        goal.setText(getString(R.string.macro_goal, (int) Math.round(target)));
        boolean isOver = eaten > target;
        over.setVisibility(isOver ? View.VISIBLE : View.GONE);
        if (isOver) {
            over.setText(getString(R.string.macro_over_short, (int) Math.round(eaten - target)));
            over.setTextColor(ContextCompat.getColor(requireContext(), overColorRes));
        }
        bar.setVisibility(View.VISIBLE);
        int percent = (int) Math.round(Math.max(0, Math.min(100, eaten / target * 100)));
        bar.setProgressCompat(percent, UiMotion.isEnabled(requireContext()));
    }

    /** Số lớn chạy tới giá trị mới thay vì nhảy thẳng. */
    private void countTo(TextView tv, double value, String prefix) {
        if (countAnimator != null) countAnimator.cancel();
        if (!UiMotion.isEnabled(tv.getContext()) || shownBig == (float) value) {
            shownBig = (float) value;
            tv.setText(getString(R.string.kcal_value, prefix + fmt(shownBig)));
            countAnimator = null;
            return;
        }
        countAnimator = ValueAnimator.ofFloat(shownBig, (float) value).setDuration(280);
        countAnimator.setInterpolator(new DecelerateInterpolator());
        countAnimator.addUpdateListener(a -> {
            shownBig = (float) a.getAnimatedValue();
            tv.setText(getString(R.string.kcal_value, prefix + fmt(shownBig)));
        });
        countAnimator.start();
    }

    @Override
    public void onDestroyView() {
        View root = getView();
        if (root != null && hideNoticeTask != null) root.findViewById(R.id.cardHomeNotice).removeCallbacks(hideNoticeTask);
        hideNoticeTask = null;
        if (countAnimator != null) countAnimator.end();
        countAnimator = null;
        super.onDestroyView();
    }

    private static String fmt(double v) {
        return String.format(VI, "%,d", Math.round(v));
    }
}
