package com.example.nutrisnap;

import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;

import android.view.View;
import androidx.test.espresso.UiController;
import androidx.test.espresso.ViewAction;
import androidx.test.espresso.action.ViewActions;
import org.hamcrest.Matcher;

/**
 * Bấm có thử lại khi emulator chậm biến cú tap thành nhấn giữ ("Overslept and turned a tap into a long press").
 * Nhấn giữ trên tab BottomNavigation chỉ hiện tooltip, không chọn tab; click() thường bỏ qua mà không báo lỗi.
 * Dùng cơ chế rollback của Espresso: không làm gì rồi bấm lại. Bấm vẫn không ăn thì assertion sau đó vẫn lỗi.
 */
final class TapActions {
    private TapActions() { }

    static ViewAction tap() {
        return ViewActions.click(new ViewAction() {
            @Override public Matcher<View> getConstraints() { return isDisplayed(); }
            @Override public String getDescription() { return "bỏ qua nhấn giữ, bấm lại"; }
            @Override public void perform(UiController ui, View view) { ui.loopMainThreadUntilIdle(); }
        });
    }
}
