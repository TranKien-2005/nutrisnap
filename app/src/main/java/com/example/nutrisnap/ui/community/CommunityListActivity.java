package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.CommunityViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.List;

/** Đã lưu, Bài của tôi (lọc trạng thái), Trang thành viên (chặn/báo cáo) và Danh sách đã chặn (U26–U29). */
public class CommunityListActivity extends BaseActivity implements PostAdapter.Listener {
    private static final String EXTRA_MODE = "mode", EXTRA_USER = "user", EXTRA_NAME = "name";
    private static final String BLOCKED = "BLOCKED";

    public static Intent saved(Context c) { return new Intent(c, CommunityListActivity.class).putExtra(EXTRA_MODE, "SAVED"); }
    public static Intent mine(Context c) { return new Intent(c, CommunityListActivity.class).putExtra(EXTRA_MODE, "MINE"); }
    public static Intent blocked(Context c) { return new Intent(c, CommunityListActivity.class).putExtra(EXTRA_MODE, BLOCKED); }
    public static Intent author(Context c, String id, String name) {
        return new Intent(c, CommunityListActivity.class).putExtra(EXTRA_MODE, "AUTHOR").putExtra(EXTRA_USER, id).putExtra(EXTRA_NAME, name);
    }

    private CommunityViewModel vm;
    private PostAdapter adapter;
    private LinearLayout header;
    private TextView empty;
    private SwipeRefreshLayout refresh;
    private RecyclerView rv;
    private String mode;
    private boolean stale;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_community_list);
        mode = String.valueOf(getIntent().getStringExtra(EXTRA_MODE));
        MaterialToolbar bar = findViewById(R.id.toolbar);
        bar.setNavigationOnClickListener(v -> finish());
        header = findViewById(R.id.cmlHeader);
        empty = findViewById(R.id.cmEmpty);
        refresh = findViewById(R.id.cmRefresh);
        rv = findViewById(R.id.cmList);
        vm = new ViewModelProvider(this).get(CommunityViewModel.class);
        adapter = new PostAdapter(this, false);
        LinearLayoutManager lm = new LinearLayoutManager(this);
        rv.setLayoutManager(lm);
        rv.setAdapter(adapter);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView r, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) vm.loadMore();
            }
        });
        vm.message().observe(this, e -> {
            String key = e.getIfNotHandled();
            if (key != null) Toast.makeText(this, CommunityUi.message(this, key), Toast.LENGTH_SHORT).show();
            if ("unblocked".equals(key) && BLOCKED.equals(mode)) loadBlocked();
        });
        vm.error().observe(this, e -> CommunityUi.error(this, e.getIfNotHandled()));

        if (BLOCKED.equals(mode)) {
            bar.setTitle(R.string.cm_blocked_list_title);
            refresh.setOnRefreshListener(this::loadBlocked);
            loadBlocked();
            return;
        }
        vm.mode = CommunityViewModel.Mode.valueOf(mode);
        vm.authorId = getIntent().getStringExtra(EXTRA_USER);
        switch (vm.mode) {
            case SAVED: bar.setTitle(R.string.cm_saved); break;
            case MINE: bar.setTitle(R.string.cm_my_posts); statusFilter(); break;
            default: bar.setTitle(getIntent().getStringExtra(EXTRA_NAME));
        }
        refresh.setOnRefreshListener(vm::refresh);
        vm.posts().observe(this, this::render);
        vm.loading().observe(this, r -> {
            if (r == null) return;
            refresh.setRefreshing(r.isLoading() && adapter.getItemCount() == 0);
            if (r.error != null && adapter.getItemCount() == 0) { empty.setText(r.error.message); empty.setVisibility(View.VISIBLE); }
        });
        vm.author().observe(this, this::authorHeader);
        com.example.nutrisnap.data.CommunityChanges.version().observe(this, version -> {
            if (vm.onCommunityChanged(version)) stale = false;
        });
        if (state == null || vm.posts().getValue() == null || vm.posts().getValue().isEmpty()) vm.refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (stale && !BLOCKED.equals(mode)) { stale = false; vm.refresh(); }
    }

    private void render(List<Post> posts) {
        adapter.submitList(posts);
        Resource<Boolean> l = vm.loading().getValue();
        boolean loading = l != null && l.isLoading();
        if (!loading) refresh.setRefreshing(false);
        boolean none = posts == null || posts.isEmpty();
        int text = vm.mode == CommunityViewModel.Mode.SAVED ? R.string.cm_empty_saved
                : vm.mode == CommunityViewModel.Mode.MINE ? R.string.cm_empty_mine : R.string.cm_empty_author;
        empty.setText(text);
        empty.setVisibility(none && !loading ? View.VISIBLE : View.GONE);
    }

    private void statusFilter() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        ChipGroup group = new ChipGroup(this);
        group.setSingleSelection(true);
        group.setSelectionRequired(true);
        group.setSingleLine(true);
        int pad = CommunityUi.dp(this, 16);
        group.setPadding(pad, 0, pad, 0);
        scroll.addView(group);
        header.addView(scroll);
        String[] values = {null, CommunityModels.PUBLISHED, CommunityModels.PENDING, CommunityModels.REVIEW,
                CommunityModels.BLOCKED, CommunityModels.HIDDEN};
        for (String v : values) {
            Chip chip = (Chip) getLayoutInflater().inflate(R.layout.chip_community_topic, group, false);
            chip.setId(View.generateViewId());
            chip.setText(v == null ? getString(R.string.cm_filter_all) : CommunityUi.statusLabel(this, v));
            chip.setChecked(v == null ? vm.mineStatus == null : v.equals(vm.mineStatus));
            chip.setOnClickListener(b -> vm.setMineStatus(v));
            group.addView(chip);
        }
    }

    private void authorHeader(@Nullable CommunityModels.Author a) {
        header.removeAllViews();
        if (a == null) return;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = CommunityUi.dp(this, 16);
        row.setPadding(pad, CommunityUi.dp(this, 8), pad, CommunityUi.dp(this, 8));
        ImageView avatar = new ImageView(this);
        avatar.setContentDescription(getString(R.string.cm_author_avatar, a.name));
        row.addView(avatar, new LinearLayout.LayoutParams(CommunityUi.dp(this, 56), CommunityUi.dp(this, 56)));
        CommunityUi.avatar(avatar, a.avatar);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tp.setMarginStart(CommunityUi.dp(this, 12));
        row.addView(texts, tp);
        TextView name = new TextView(this);
        name.setText(a.name);
        name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
        texts.addView(name);
        TextView count = new TextView(this);
        count.setText(getString(R.string.cm_author_posts, a.postCount));
        count.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodySmall);
        texts.addView(count);
        header.addView(row);
        if (a.mine) return;
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(pad, 0, pad, CommunityUi.dp(this, 4));
        MaterialButton block = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        block.setText(a.blockedByMe ? getString(R.string.cm_unblock) : getString(R.string.cm_block_user_short));
        block.setIconResource(R.drawable.ic_block);
        block.setOnClickListener(v -> {
            if (a.blockedByMe) vm.block(a.id, false);
            else CommunityUi.confirm(this, getString(R.string.cm_block_confirm, a.name), R.string.cm_block_user_short, () -> vm.block(a.id, true));
        });
        actions.addView(block);
        MaterialButton report = new MaterialButton(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        report.setText(R.string.cm_report_user);
        report.setIconResource(R.drawable.ic_flag);
        report.setOnClickListener(v -> CommunityUi.report(this, (reason, detail) -> vm.report("user", a.id, reason, detail)));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.setMarginStart(CommunityUi.dp(this, 8));
        actions.addView(report, rp);
        header.addView(actions);
    }

    // ---------- Đã chặn ----------
    private void loadBlocked() {
        refresh.setRefreshing(true);
        rv.setVisibility(View.GONE);
        ServiceLocator.community().blocks(r -> {
            refresh.setRefreshing(false);
            header.removeAllViews();
            if (r.error != null) { empty.setText(r.error.message); empty.setVisibility(View.VISIBLE); return; }
            List<CommunityModels.Blocked> items = r.data == null ? java.util.Collections.emptyList() : r.data.items;
            empty.setText(R.string.cm_empty_blocked);
            empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            int pad = CommunityUi.dp(this, 16);
            for (CommunityModels.Blocked b : items) {
                LinearLayout row = new LinearLayout(this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(pad, CommunityUi.dp(this, 6), pad, CommunityUi.dp(this, 6));
                ImageView avatar = new ImageView(this);
                avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(avatar, new LinearLayout.LayoutParams(CommunityUi.dp(this, 40), CommunityUi.dp(this, 40)));
                CommunityUi.avatar(avatar, b.avatar);
                TextView name = new TextView(this);
                name.setText(b.name);
                name.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
                LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
                np.setMarginStart(CommunityUi.dp(this, 12));
                row.addView(name, np);
                MaterialButton unblock = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                unblock.setText(R.string.cm_unblock);
                unblock.setOnClickListener(v -> vm.block(b.userId, false));
                row.addView(unblock);
                header.addView(row);
            }
        });
    }

    // ---------- PostAdapter.Listener ----------
    @Override public void open(Post p) { stale = true; startActivity(PostDetailActivity.intent(this, p.id)); }
    @Override public void author(Post p) {
        if (vm.mode == CommunityViewModel.Mode.AUTHOR) return;
        startActivity(author(this, p.authorId, p.authorName));
    }
    @Override public void like(Post p) { vm.toggleLike(p); }
    @Override public void save(Post p) { vm.toggleSave(p); }
    @Override public void more(Post p, View anchor) { stale = p.mine; PostMenu.show(this, p, anchor, PostMenu.of(vm)); }
}
