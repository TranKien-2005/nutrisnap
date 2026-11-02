package com.example.nutrisnap.data.model;

import java.util.List;

/** Dữ liệu hồ sơ / mục tiêu (khớp backend/app/schemas/profile.py). */
public final class ProfileModels {

    private ProfileModels() { }

    /** GET /me */
    public static class MeResponse {
        public String id;
        public String email;
        public String role;
        public Profile profile;
        public Goal goal;                 // null nếu chưa thiết lập
        public boolean profileCompleted;
        public String avatarUrl;          // link ký tạm, null nếu chưa có ảnh
    }

    public static class Profile {
        public String displayName;
        public String avatarPath;
        public String gender;             // "male" | "female"
        public String birthDate;          // "yyyy-MM-dd"
        public Double heightCm;
        public Double weightKg;
        public String activityLevel;      // sedentary | light | moderate | active | very_active
        public String dietType;
        public List<String> allergies;
        public List<String> healthFlags;  // pregnant | breastfeeding | chronic_condition
        public boolean shareImagesForTraining;
    }

    public static class Goal {
        public long id;
        public String goalType;           // lose | maintain | gain | muscle
        public Double targetWeightKg;
        public Double paceKgPerWeek;
        public Double bmr;
        public Double tdee;
        public double dailyKcal;
        public Double proteinG;
        public Double carbG;
        public Double fatG;
        public Integer waterMl;
    }

    /**
     * PUT /me. Gson bỏ qua trường null khi gửi, nên chỉ trường nào được gán mới được cập nhật
     * (backend dùng exclude_unset). Dùng kiểu đối tượng (Double, Boolean) để phân biệt "không gửi".
     */
    public static class ProfileUpdate {
        public String displayName;
        public String gender;
        public String birthDate;
        public Double heightCm;
        public Double weightKg;
        public String activityLevel;
        public String dietType;
        public List<String> allergies;
        public List<String> healthFlags;
        public Boolean shareImagesForTraining;
    }

    /** PUT /me/goal: kết quả CalorieCalculator. */
    public static class GoalUpdate {
        public String goalType;
        public Double targetWeightKg;
        public Double paceKgPerWeek;
        public Double bmr;
        public Double tdee;
        public Double dailyKcal;
        public Double proteinG;
        public Double carbG;
        public Double fatG;
        public Integer waterMl;
    }
}
