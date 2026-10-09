package com.example.nutrisnap.ui.diary;

import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.MealModels.MealItemOut;
import com.example.nutrisnap.data.model.MealModels.MealOut;
import com.example.nutrisnap.utils.DateUtils;
import com.example.nutrisnap.utils.MealTypes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Danh sách bữa ăn dùng chung cho trang chủ (U11, phẳng) và nhật ký (U10, nhóm theo loại bữa có tiêu đề).
 * Calo mỗi bữa là total_kcal do backend cộng.
 */
public class MealAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnMealClick { void onClick(MealOut meal); }

    private static final int TYPE_HEADER = 0, TYPE_MEAL = 1;
    private static final Locale VI = new Locale("vi", "VN");

    /** Một dòng: tiêu đề loại bữa (header != null) hoặc một bữa ăn. */
    private static final class Row {
        final String header;
        final MealOut meal;

        Row(String header, MealOut meal) {
            this.header = header;
            this.meal = meal;
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final OnMealClick onClick;
    private final boolean grouped;
    private String[] typeLabels = new String[0];

    public MealAdapter(boolean grouped, OnMealClick onClick) {
        this.grouped = grouped;
        this.onClick = onClick;
    }

    @SuppressWarnings("NotifyDataSetChanged")   // vài bữa / ngày: vẽ lại cả danh sách là đủ nhanh
    public void submit(@NonNull List<MealOut> meals, @NonNull String[] mealTypeLabels) {
        typeLabels = mealTypeLabels;
        rows.clear();
        if (grouped) {
            for (String code : MealTypes.CODES) {                 // sáng, trưa, tối, phụ
                boolean first = true;
                for (MealOut m : meals) {
                    if (!code.equals(m.mealType)) continue;
                    if (first) rows.add(new Row(mealTypeLabels[MealTypes.indexOf(code)], null));
                    first = false;
                    rows.add(new Row(null, m));
                }
            }
        } else {
            for (MealOut m : meals) rows.add(new Row(null, m));
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(int position) {
        return rows.get(position).header != null ? TYPE_HEADER : TYPE_MEAL;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inf = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_HEADER) {
            return new RecyclerView.ViewHolder(inf.inflate(R.layout.item_meal_header, parent, false)) { };
        }
        return new MealHolder(inf.inflate(R.layout.item_meal, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Row row = rows.get(position);
        if (row.header != null) {
            ((TextView) holder.itemView).setText(row.header);
            return;
        }
        MealHolder h = (MealHolder) holder;
        MealOut m = row.meal;
        String time = DateUtils.timeOf(m.eatenAt);
        h.type.setText(grouped ? time : typeLabels[MealTypes.indexOf(m.mealType)] + " · " + time);
        h.items.setText(itemNames(m.items));
        h.kcal.setText(String.format(VI, "%,.0f kcal", m.totalKcal));
        if (m.imageUrl != null) {
            ImageViewCompat.setImageTintList(h.thumb, null);       // ảnh thật: không phủ màu
            Glide.with(h.thumb).load(m.imageUrl).placeholder(R.drawable.bg_placeholder).centerCrop().into(h.thumb);
        } else {
            Glide.with(h.thumb).clear(h.thumb);
            h.thumb.setImageResource(R.drawable.ic_image);         // bữa nhập tay: icon mặc định, tô xám
            ImageViewCompat.setImageTintList(h.thumb, ColorStateList.valueOf(
                    ContextCompat.getColor(h.thumb.getContext(), R.color.placeholder_stroke)));
        }
        h.itemView.setOnClickListener(v -> onClick.onClick(m));
    }

    @Override
    public int getItemCount() {
        return rows.size();
    }

    static String itemNames(List<MealItemOut> items) {
        if (items == null || items.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (MealItemOut i : items) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(i.nameSnapshot);
        }
        return sb.toString();
    }

    static final class MealHolder extends RecyclerView.ViewHolder {
        final ImageView thumb;
        final TextView type, items, kcal;

        MealHolder(View v) {
            super(v);
            thumb = v.findViewById(R.id.ivMealThumb);
            type = v.findViewById(R.id.tvMealType);
            items = v.findViewById(R.id.tvMealItems);
            kcal = v.findViewById(R.id.tvMealKcal);
        }
    }
}
