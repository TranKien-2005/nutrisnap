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
        com.example.nutrisnap.viewmodel.admin.AdminGateViewModel gate = new ViewModelProvider(requireActivity())
                .get(com.example.nutrisnap.viewmodel.admin.AdminGateViewModel.class);
        View admin = v.findViewById(R.id.btnMeAdmin);
        // Chỉ hiện khi server xác nhận: /admin/me 200 có quyền admin, hoặc 403 MFA_REQUIRED (server báo đây là
        // super_admin cần TOTP). Lỗi/403 khác hoặc đang tải: ẩn. Không đọc vai trò từ bộ nhớ máy.
        final boolean[] needsMfa = {false};
        gate.access().observe(getViewLifecycleOwner(), r -> {
            boolean ok = r != null && r.status == com.example.nutrisnap.utils.Resource.Status.SUCCESS
                    && r.data != null && r.data.isAdmin();
            needsMfa[0] = r != null && r.error != null && r.error.httpStatus == 403 && r.error.is("MFA_REQUIRED");
            admin.setVisibility(ok || needsMfa[0] ? View.VISIBLE : View.GONE);
        });
        admin.setOnClickListener(b -> startActivity(new Intent(requireContext(), needsMfa[0]
                ? com.example.nutrisnap.ui.admin.AdminMfaActivity.class
                : com.example.nutrisnap.ui.admin.AdminActivity.class)));
        ProfileViewModel vm = new ViewModelProvider(requireActivity()).get(ProfileViewModel.class);
        v.findViewById(R.id.btnMeProfile).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        v.findViewById(R.id.btnMeFoods).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), MyFoodsActivity.class)));
        v.findViewById(R.id.btnMeStats).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.stats.StatsActivity.class)));
        v.findViewById(R.id.btnMeWeight).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WeightActivity.class)));
        v.findViewById(R.id.btnMeWater).setOnClickListener(b ->
                startActivity(new Intent(requireContext(), WaterActivity.class)));
        v.findViewById(R.id.btnMeBadges).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.settings.BadgesActivity.class)));
        v.findViewById(R.id.btnMeNotifications).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.settings.NotificationsActivity.class)));
        v.findViewById(R.id.btnMeSettings).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.settings.SettingsActivity.class)));
        v.findViewById(R.id.btnMeAi).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)));
        v.findViewById(R.id.btnMeAiSettings).setOnClickListener(b -> startActivity(new Intent(requireContext(), com.example.nutrisnap.ui.assistant.AssistantActivity.class)
                .putExtra(com.example.nutrisnap.ui.assistant.AssistantActivity.EXTRA_SETTINGS,true)));
        vm.me().observe(getViewLifecycleOwner(), r -> {
            if (r == null || r.data == null) return;
            String name = r.data.profile != null ? r.data.profile.displayName : null;
            String shown = name != null && !name.isEmpty() ? name : getString(R.string.no_name);
            ((TextView) v.findViewById(R.id.tvMeName)).setText(shown);
            ((TextView) v.findViewById(R.id.tvMeInitial)).setText(shown.substring(0, shown.offsetByCodePoints(0, 1)).toUpperCase());
            ((TextView) v.findViewById(R.id.tvMeEmail)).setText(r.data.email);
            AvatarLoader.show(v.findViewById(R.id.ivMeAvatar), r.data);
        });
        if (vm.me().getValue() == null) vm.load();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) new ViewModelProvider(requireActivity()).get(ProfileViewModel.class).load();   // vừa đổi ảnh / tên ở màn Hồ sơ
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden) new ViewModelProvider(requireActivity()).get(ProfileViewModel.class).load();
    }
}
