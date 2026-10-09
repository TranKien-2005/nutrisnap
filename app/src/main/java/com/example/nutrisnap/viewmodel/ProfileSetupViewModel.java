package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.ProfileModels.GoalUpdate;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.data.model.ProfileModels.ProfileUpdate;
import com.example.nutrisnap.utils.CalorieCalculator;
import com.example.nutrisnap.utils.CalorieCalculator.ActivityLevel;
import com.example.nutrisnap.utils.CalorieCalculator.Gender;
import com.example.nutrisnap.utils.CalorieCalculator.GoalType;
import com.example.nutrisnap.utils.Resource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Thiết lập / sửa hồ sơ và mục tiêu (U03 + U04).
 * Activity gửi dữ liệu form mỗi khi người dùng sửa một ô -> ViewModel tính lại ngay (preview),
 * khi bấm Lưu thì kiểm tra hợp lệ rồi gọi PUT /me và PUT /me/goal.
 */
public class ProfileSetupViewModel extends ViewModel {

    public static final String F_BIRTH = "birth", F_HEIGHT = "height", F_WEIGHT = "weight",
            F_ACTIVITY = "activity", F_TARGET = "target", F_GENDER = "gender", F_GOAL = "goal";

    /** Ảnh chụp dữ liệu form tại một thời điểm. Số dạng Double, null = chưa nhập / sai. */
    public static class Form {
        public String displayName;
        public Gender gender;
        public int[] birthDate;          // {năm, tháng (1-12), ngày} hoặc null
        public Double heightCm, weightKg, targetWeightKg;
        public ActivityLevel activity;
        public GoalType goal;
        public double pace = 0.5;
        public String dietType;
        public String allergiesText;
        public boolean pregnant, condition;
    }

    /** Kết quả xem trước để hiển thị trong thẻ "Chỉ số của bạn". */
    public static class Preview {
        public final CalorieCalculator.Result result;   // null nếu chưa đủ dữ liệu
        public final String missingMessage;
        public final boolean loseAllowed;
        public final Integer age;

        Preview(CalorieCalculator.Result result, String missingMessage, boolean loseAllowed, Integer age) {
            this.result = result;
            this.missingMessage = missingMessage;
            this.loseAllowed = loseAllowed;
            this.age = age;
        }
    }

    private final MutableLiveData<Preview> preview = new MutableLiveData<>();
    private final MutableLiveData<Map<String, String>> fieldErrors = new MutableLiveData<>(new HashMap<>());
    private final MutableLiveData<Resource<MeResponse>> loadState = new MutableLiveData<>();
    private final MutableLiveData<Resource<MeResponse>> saveState = new MutableLiveData<>();
    private boolean loadedOnce = false;
    private boolean prefillTaken = false;

    /** Trả true đúng MỘT lần: Activity điền sẵn dữ liệu cũ vào form, xoay màn hình không điền đè. */
    public boolean takePrefill() {
        if (prefillTaken) return false;
        prefillTaken = true;
        return true;
    }

    public LiveData<Preview> preview() { return preview; }
    public LiveData<Map<String, String>> fieldErrors() { return fieldErrors; }
    public LiveData<Resource<MeResponse>> loadState() { return loadState; }
    public LiveData<Resource<MeResponse>> saveState() { return saveState; }

    /** Tải hồ sơ hiện có để điền sẵn (chỉ một lần, xoay màn hình không tải lại). */
    public void loadExisting() {
        if (loadedOnce) return;
        loadedOnce = true;
        loadState.setValue(Resource.loading());
        ServiceLocator.profile().getMe(loadState::setValue);
    }

    public void onFormChanged(Form f) {
        Integer age = ageOf(f.birthDate);
        boolean loseAllowed = age == null || CalorieCalculator.canChooseLose(age, f.pregnant, f.condition);
        String missing = null;
        if (f.gender == null) missing = "Chọn giới tính";
        else if (age == null) missing = "Chọn ngày sinh";
        else if (f.heightCm == null || f.weightKg == null) missing = "Nhập chiều cao và cân nặng";
        else if (f.activity == null) missing = "Chọn mức vận động";
        else if (f.goal == null) missing = "Chọn mục tiêu";

        CalorieCalculator.Result result = null;
        if (missing == null) {
            GoalType goal = (f.goal == GoalType.LOSE && !loseAllowed) ? GoalType.MAINTAIN : f.goal;
            try {
                result = CalorieCalculator.calculate(new CalorieCalculator.Input(
                        f.gender, age, f.heightCm, f.weightKg, f.activity, goal, f.pace));
            } catch (IllegalArgumentException e) {
                missing = e.getMessage();
            }
        }
        preview.setValue(new Preview(result, missing, loseAllowed, age));
    }

    public void save(Form f) {
        Resource<MeResponse> s = saveState.getValue();
        if (s != null && s.isLoading()) return;

        Map<String, String> errors = validate(f);
        fieldErrors.setValue(errors);
        Preview p = preview.getValue();
        if (!errors.isEmpty() || p == null || p.result == null) return;

        CalorieCalculator.Result r = p.result;
        ProfileUpdate profile = new ProfileUpdate();
        profile.displayName = f.displayName == null || f.displayName.trim().isEmpty() ? null : f.displayName.trim();
        profile.gender = f.gender == Gender.MALE ? "male" : "female";
        profile.birthDate = String.format(Locale.US, "%04d-%02d-%02d", f.birthDate[0], f.birthDate[1], f.birthDate[2]);
        profile.heightCm = f.heightCm;
        profile.weightKg = f.weightKg;
        profile.activityLevel = f.activity.apiValue;
        profile.dietType = f.dietType;
        profile.allergies = splitAllergies(f.allergiesText);
        List<String> flags = new ArrayList<>();
        if (f.pregnant) flags.add("pregnant");
        if (f.condition) flags.add("chronic_condition");
        profile.healthFlags = flags;

        GoalUpdate goal = new GoalUpdate();
        goal.goalType = f.goal.apiValue;
        goal.targetWeightKg = f.goal == GoalType.MAINTAIN ? null : f.targetWeightKg;
        goal.paceKgPerWeek = f.goal == GoalType.LOSE ? f.pace : null;
        goal.bmr = round1(r.bmr);
        goal.tdee = round1(r.tdee);
        goal.dailyKcal = (double) r.targetKcal;
        goal.proteinG = (double) r.proteinG;
        goal.carbG = (double) r.carbG;
        goal.fatG = (double) r.fatG;
        goal.waterMl = r.waterMl;

        saveState.setValue(Resource.loading());
        ServiceLocator.profile().saveProfileAndGoal(profile, goal, saveState::setValue);
    }

    private Map<String, String> validate(Form f) {
        Map<String, String> e = new HashMap<>();
        if (f.gender == null) e.put(F_GENDER, "Chọn giới tính");
        Integer age = ageOf(f.birthDate);
        if (age == null) e.put(F_BIRTH, "Chọn ngày sinh");
        else if (age < 13 || age > 100) e.put(F_BIRTH, "Tuổi phải từ 13 đến 100");
        if (f.heightCm == null || f.heightCm < 100 || f.heightCm > 250) e.put(F_HEIGHT, "Chiều cao 100–250 cm");
        if (f.weightKg == null || f.weightKg < 25 || f.weightKg > 300) e.put(F_WEIGHT, "Cân nặng 25–300 kg");
        if (f.activity == null) e.put(F_ACTIVITY, "Chọn mức vận động");
        if (f.goal == null) {
            e.put(F_GOAL, "Chọn mục tiêu");
        } else if (f.goal != GoalType.MAINTAIN) {
            if (f.targetWeightKg == null || f.targetWeightKg < 25 || f.targetWeightKg > 300) {
                e.put(F_TARGET, "Cân nặng mục tiêu 25–300 kg");
            } else if (f.weightKg != null) {
                if (f.goal == GoalType.LOSE && f.targetWeightKg >= f.weightKg)
                    e.put(F_TARGET, "Mục tiêu giảm cân phải nhỏ hơn cân nặng hiện tại");
                if ((f.goal == GoalType.GAIN || f.goal == GoalType.MUSCLE) && f.targetWeightKg < f.weightKg)
                    e.put(F_TARGET, "Mục tiêu tăng cân phải lớn hơn hoặc bằng cân nặng hiện tại");
            }
        }
        if (f.goal == GoalType.LOSE && age != null && !CalorieCalculator.canChooseLose(age, f.pregnant, f.condition)) {
            e.put(F_GOAL, "Với độ tuổi / tình trạng sức khỏe này, hãy hỏi chuyên gia trước khi giảm cân");
        }
        return e;
    }

    static Integer ageOf(int[] birth) {
        if (birth == null) return null;
        Calendar now = Calendar.getInstance();
        return CalorieCalculator.ageOn(birth[0], birth[1], birth[2],
                now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
    }

    private static List<String> splitAllergies(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        for (String s : Arrays.asList(text.split("[,;]"))) {
            if (!s.trim().isEmpty()) out.add(s.trim());
        }
        return out;
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
