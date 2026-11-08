package com.example.nutrisnap.ui.diary;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MealItemOut;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.MealTypes;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.Locale;

/** Chi tiết một bữa ăn (U10). Thao tác Sửa / Sao chép / Xóa do Activity (MealActionHost) xử lý. */
public class MealDetailSheet extends BottomSheetDialogFragment {

    public static final String TAG = "meal_detail";
    private static final String ARG_MEAL = "meal_json";
    private static final Locale VI = new Locale("vi", "VN");

    public static MealDetailSheet newInstance(MealOut meal) {
        MealDetailSheet s = new MealDetailSheet();
        Bundle b = new Bundle();
        b.putString(ARG_MEAL, ApiClient.GSON.toJson(meal));
        s.setArguments(b);
        return s;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.sheet_meal_detail, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        MealOut meal = ApiClient.GSON.fromJson(requireArguments().getString(ARG_MEAL), MealOut.class);
        String[] labels = getResources().getStringArray(R.array.meal_types);

        ImageView iv = v.findViewById(R.id.ivSheetImage);
        if (meal.imageUrl != null) Glide.with(this).load(meal.imageUrl).into(iv);
        else iv.setVisibility(View.GONE);

        ((TextView) v.findViewById(R.id.tvSheetTitle)).setText(labels[MealTypes.indexOf(meal.mealType)] + " · "
                + DateUtils.timeOf(meal.eatenAt));
        ((TextView) v.findViewById(R.id.tvSheetDate)).setText(DateUtils.dayLabel(DateUtils.localDateOf(meal.eatenAt), DateUtils.today()));
        ((TextView) v.findViewById(R.id.tvSheetTotal)).setText(String.format(VI, "%,.0f kcal · ", meal.totalKcal)
                + getString(R.string.macros_short, meal.totalProtein, meal.totalCarb, meal.totalFat));

        LinearLayout box = v.findViewById(R.id.containerSheetItems);
        if (meal.items != null) {
            for (MealItemOut it : meal.items) {
                TextView tv = new TextView(requireContext());
                tv.setTextAppearance(R.style.TextAppearance_NutriSnap_BodyMedium);
                tv.setPadding(0, 8, 0, 8);
                String line = String.format(VI, "%s · %.0f g · %.0f kcal", it.nameSnapshot, it.grams, it.kcal);
                tv.setText(it.isManual ? line + " " + getString(R.string.manual_tag) : line);
                box.addView(tv);
            }
        }

        MealActionHost host = (MealActionHost) requireActivity();
        v.findViewById(R.id.btnSheetEdit).setOnClickListener(b -> { dismiss(); host.onEditMeal(meal); });
        v.findViewById(R.id.btnSheetCopy).setOnClickListener(b -> { dismiss(); host.onCopyMeal(meal); });
        v.findViewById(R.id.btnSheetDelete).setOnClickListener(b -> { dismiss(); host.onDeleteMeal(meal); });
        v.findViewById(R.id.btnSheetShare).setOnClickListener(b -> {
            dismiss();
            startActivity(com.example.nutrisnap.ui.community.ComposePostActivity.create(requireContext(), meal.id));
        });
    }
}
