package com.example.nutrisnap.ui.diary;

import android.content.Context;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.nutrisnap.R;
import com.example.nutrisnap.utils.DateUtils;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

/** Dải 7 ngày của tuần đang xem: chạm chọn ngày, vuốt ngang đổi tuần. Không chọn được ngày tương lai. */
public class WeekStripView extends LinearLayout {

    public interface OnDayPicked { void onDayPicked(@NonNull LocalDate day); }

    private static final int DAYS = 7;
    private static final float FLING_MIN_PX = 200f;

    private final TextView[] labels = new TextView[DAYS];
    private final TextView[] numbers = new TextView[DAYS];
    private final View[] cells = new View[DAYS];
    private final GestureDetector swipe;
    @Nullable private OnDayPicked listener;
    @Nullable private LocalDate selected;

    public WeekStripView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        String[] names = getResources().getStringArray(R.array.week_days);
        LayoutInflater inflater = LayoutInflater.from(context);
        for (int i = 0; i < DAYS; i++) {
            View cell = inflater.inflate(R.layout.item_week_day, this, false);
            labels[i] = cell.findViewById(R.id.tvWeekDay);
            numbers[i] = cell.findViewById(R.id.tvWeekNumber);
            labels[i].setText(names[i]);
            cells[i] = cell;
            addView(cell, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        }
        setGravity(Gravity.CENTER);
        swipe = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(@Nullable MotionEvent down, @NonNull MotionEvent up, float vx, float vy) {
                if (down == null || selected == null) return false;
                float dx = up.getX() - down.getX();
                if (Math.abs(dx) < FLING_MIN_PX || Math.abs(dx) < Math.abs(up.getY() - down.getY())) return false;
                LocalDate target = selected.plusWeeks(dx < 0 ? 1 : -1);
                LocalDate today = DateUtils.today();
                pick(target.isAfter(today) ? today : target);
                return true;
            }
        });
    }

    public void setOnDayPicked(@Nullable OnDayPicked l) {
        listener = l;
    }

    /** Vuốt ngang được xử lý trước khi chạm tới từng ô ngày. */
    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        return swipe.onTouchEvent(e);
    }

    private void pick(@NonNull LocalDate day) {
        if (day.equals(selected)) return;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (listener != null) listener.onDayPicked(day);
    }

    public void show(@NonNull LocalDate day) {
        selected = day;
        LocalDate today = DateUtils.today();
        LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        int ink = ContextCompat.getColor(getContext(), R.color.studio_ink);
        int soft = ContextCompat.getColor(getContext(), R.color.studio_secondary_ink);
        int faint = ContextCompat.getColor(getContext(), R.color.studio_secondary_ink);
        int onSelected = ContextCompat.getColor(getContext(), R.color.studio_cream);
        for (int i = 0; i < DAYS; i++) {
            LocalDate d = monday.plusDays(i);
            boolean future = d.isAfter(today), chosen = d.equals(day);
            TextView n = numbers[i];
            n.setText(String.valueOf(d.getDayOfMonth()));
            n.setBackgroundResource(chosen ? R.drawable.bg_day_selected : d.equals(today) ? R.drawable.bg_day_today : 0);
            n.setTextColor(chosen ? onSelected : future ? faint : ink);
            labels[i].setTextColor(future ? faint : soft);
            cells[i].setEnabled(!future);
            cells[i].setContentDescription(getContext().getString(R.string.cd_day_pick, DateUtils.dayLabel(d, today)));
            cells[i].setSelected(chosen);
            cells[i].setOnClickListener(future ? null : v -> pick(d));
        }
    }
}
