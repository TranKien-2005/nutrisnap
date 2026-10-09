package com.example.nutrisnap.ui.main;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.nutrisnap.R;

/** Tab Thống kê: chỗ giữ cho GĐ7 (biểu đồ 7 / 30 ngày, cân nặng). */
public class StatsPlaceholderFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_placeholder, container, false);
    }
}
