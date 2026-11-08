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
    private BlockedAdapter blockedAdapter;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_community_list);
        CommunityUi.systemBars(this);
        mode = String.valueOf(getIntent().getStringExtra(EXTRA_MODE));
        setupIntro();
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
                if (!BLOCKED.equals(mode) && dy > 0 && lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) vm.loadMore();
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
            blockedAdapter = new BlockedAdapter();
            rv.setAdapter(blockedAdapter);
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

    private void setupIntro() {
        boolean author = "AUTHOR".equals(mode);
        findViewById(R.id.cmlIntro).setVisibility(author ? View.GONE : View.VISIBLE);
        if (author) return;
        boolean mine = "MINE".equals(mode), blocked = BLOCKED.equals(mode);
        ((TextView) findViewById(R.id.cmlIntroTitle)).setText(mine ? R.string.cm_my_posts
                : blocked ? R.string.cm_blocked_list_title : R.string.cm_saved);
        ((TextView) findViewById(R.id.cmlIntroBody)).setText(mine ? R.string.cm_design_mine_body
                : blocked ? R.string.cm_design_blocked_body : R.string.cm_design_saved_body);
        ((ImageView) findViewById(R.id.cmlIntroIcon)).setImageResource(mine ? R.drawable.ic_edit
                : blocked ? R.drawable.ic_block : R.drawable.ic_bookmark);
        TextView state = findViewById(R.id.cmEmpty);
        state.setCompoundDrawablesWithIntrinsicBounds(0, mine ? R.drawable.ic_edit
                : blocked ? R.drawable.ic_block : R.drawable.ic_bookmark, 0, 0);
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
        View profile = getLayoutInflater().inflate(R.layout.community_profile_header, header, false);
        header.addView(profile);
        ImageView avatar = profile.findViewById(R.id.cmpAvatar);
        avatar.setContentDescription(getString(R.string.cm_author_avatar, a.name));
        CommunityUi.avatar(avatar, a.avatar);
        ((TextView) profile.findViewById(R.id.cmpName)).setText(a.name);
        ((TextView) profile.findViewById(R.id.cmpCount)).setText(getString(R.string.cm_author_posts, a.postCount));
        profile.findViewById(R.id.cmpActions).setVisibility(a.mine ? View.GONE : View.VISIBLE);
        if (a.mine) return;
        MaterialButton block = profile.findViewById(R.id.cmpBlock);
        block.setText(a.blockedByMe ? getString(R.string.cm_unblock) : getString(R.string.cm_block_user_short));
        block.setIconResource(R.drawable.ic_block);
        block.setOnClickListener(v -> {
            if (a.blockedByMe) vm.block(a.id, false);
            else CommunityUi.confirm(this, getString(R.string.cm_block_confirm, a.name), R.string.cm_block_user_short, () -> vm.block(a.id, true));
        });
        MaterialButton report = profile.findViewById(R.id.cmpReport);
        report.setOnClickListener(v -> CommunityUi.report(this, (reason, detail) -> vm.report("user", a.id, reason, detail)));
    }

    // ---------- Đã chặn ----------
    private void loadBlocked() {
        refresh.setRefreshing(true);
        ServiceLocator.community().blocks(r -> {
            refresh.setRefreshing(false);
            header.removeAllViews();
            if (r.error != null) { empty.setText(r.error.message); empty.setVisibility(View.VISIBLE); return; }
            List<CommunityModels.Blocked> items = r.data == null ? java.util.Collections.emptyList() : r.data.items;
            empty.setText(R.string.cm_empty_blocked);
            empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            blockedAdapter.items = items;
            blockedAdapter.notifyDataSetChanged();
        });
    }

    private final class BlockedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private List<CommunityModels.Blocked> items = java.util.Collections.emptyList();
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            return new RecyclerView.ViewHolder(getLayoutInflater().inflate(R.layout.item_community_member, parent, false)) { };
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder h, int position) {
            CommunityModels.Blocked b = items.get(position);
            CommunityUi.avatar(h.itemView.findViewById(R.id.cmbAvatar), b.avatar);
            ((TextView) h.itemView.findViewById(R.id.cmbName)).setText(b.name);
            h.itemView.findViewById(R.id.cmbUnblock).setOnClickListener(v -> vm.block(b.userId, false));
        }
        @Override public int getItemCount() { return items.size(); }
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
