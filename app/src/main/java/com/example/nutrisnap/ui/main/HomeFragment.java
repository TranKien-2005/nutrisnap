package com.example.nutrisnap.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.ProfileModels.Goal;
import com.example.nutrisnap.data.model.ProfileModels.MeResponse;
import com.example.nutrisnap.ui.profile.ProfileActivity;
import com.example.nutrisnap.viewmodel.ProfileViewModel;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Trang chủ (U11) bản GĐ4: hiện lời chào và MỤC TIÊU ngày (calo, macro, nước) từ hồ sơ.
 * Phần "đã ăn" và danh sách bữa ăn làm ở GĐ6 (hiện là 0).
 */
public class HomeFragment extends Fragment {

    private static final Locale VI = new Locale("vi", "VN");
    private ProfileViewModel vm;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        vm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        view.findViewById(R.id.btnProfile).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        ((TextView) view.findViewById(R.id.tvToday)).setText(
                new SimpleDateFormat("EEEE, dd/MM/yyyy", VI).format(new Date()));
        view.findViewById(R.id.rvTodayMeals).setVisibility(View.GONE);
        view.findViewById(R.id.tvEmptyMeals).setVisibility(View.VISIBLE);
        ((TextView) view.findViewById(R.id.tvInsight)).setText(R.string.home_disclaimer);

        vm.me().observe(getViewLifecycleOwner(), r -> {
            if (r != null && r.data != null) render(view, r.data);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        vm.load();
    }

    private void render(View v, MeResponse me) {
        String name = me.profile != null && me.profile.displayName != null && !me.profile.displayName.isEmpty()
                ? me.profile.displayName : getString(R.string.no_name);
        ((TextView) v.findViewById(R.id.tvGreeting)).setText(getString(R.string.home_greeting, name));

        Goal g = me.goal;
        if (g == null) return;
        int target = (int) Math.round(g.dailyKcal);
        ((TextView) v.findViewById(R.id.tvKcalRemaining)).setText(String.format(VI, "%,d", target));
        ((TextView) v.findViewById(R.id.tvKcalEaten)).setText(getString(R.string.kcal_value, "0"));
        ((TextView) v.findViewById(R.id.tvKcalTarget)).setText(getString(R.string.kcal_value, String.format(VI, "%,d", target)));
        ((CircularProgressIndicator) v.findViewById(R.id.ringCalories)).setProgress(0);

        setMacro(v, R.id.tvProtein, R.id.barProtein, R.string.macro_protein, g.proteinG);
        setMacro(v, R.id.tvCarb, R.id.barCarb, R.string.macro_carb, g.carbG);
        setMacro(v, R.id.tvFat, R.id.barFat, R.string.macro_fat, g.fatG);
        int water = g.waterMl != null ? g.waterMl : 0;
        ((TextView) v.findViewById(R.id.tvWater)).setText(getString(R.string.water_progress, "0", String.format(VI, "%,d", water)));
    }

    private void setMacro(View v, int textId, int barId, int labelRes, Double targetG) {
        long t = targetG != null ? Math.round(targetG) : 0;
        ((TextView) v.findViewById(textId)).setText(getString(R.string.macro_progress, getString(labelRes), 0, t));
        ((com.google.android.material.progressindicator.LinearProgressIndicator) v.findViewById(barId)).setProgress(0);
    }
}
