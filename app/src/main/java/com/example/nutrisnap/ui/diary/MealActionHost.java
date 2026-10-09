package com.example.nutrisnap.ui.diary;

import androidx.annotation.NonNull;

import com.example.nutrisnap.data.model.MealModels.MealOut;

/** Activity chứa trang chủ / nhật ký xử lý các thao tác trên một bữa ăn (U10). */
public interface MealActionHost {
    void onEditMeal(@NonNull MealOut meal);

    void onCopyMeal(@NonNull MealOut meal);

    void onDeleteMeal(@NonNull MealOut meal);
}
