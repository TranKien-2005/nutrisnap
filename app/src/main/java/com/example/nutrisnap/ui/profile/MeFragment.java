package com.example.nutrisnap.ui.profile;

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
import com.example.nutrisnap.ui.food.MyFoodsActivity;
import com.example.nutrisnap.ui.stats.WaterActivity;
import com.example.nutrisnap.ui.stats.WeightActivity;
import com.example.nutrisnap.viewmodel.ProfileViewModel;

/** Tab Hồ sơ: tên, email; mở hồ sơ / mục tiêu (U05), "Món của tôi" (U09), cân nặng (U14), nước uống (U13). */
public class MeFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_me, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        ProfileViewModel vm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        v.findViewById(R.id.btnMeProfile).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        v.findViewById(R.id.btnMeFoods).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), MyFoodsActivity.class)));
        v.findViewById(R.id.btnMeWeight).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WeightActivity.class)));
        v.findViewById(R.id.btnMeWater).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WaterActivity.class)));
        v.findViewById(R.id.btnMeAi).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)));
        v.findViewById(R.id.btnMeAiSettings).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)
                .putExtra(com.example.nutrisnap.ui.assistant.AssistantActivity.EXTRA_SETTINGS,true)));
        vm.me().observe(getViewLifecycleOwner(), r -> {
            if (r == null || r.data == null) return;
            String name = r.data.profile != null ? r.data.profile.displayName : null;
            ((TextView) v.findViewById(R.id.tvMeName)).setText(name != null && !name.isEmpty() ? name : getString(R.string.no_name));
            ((TextView) v.findViewById(R.id.tvMeEmail)).setText(r.data.email);
        });
        if (vm.me().getValue() == null) vm.load();
    }
}
