package com.example.nutrisnap.ui.community;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.CommunityViewModel;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import java.util.List;

/** Tab Cộng đồng (U23): đồng ý nội quy lần đầu, lọc chủ đề, bảng tin tải thêm khi cuộn, viết bài. */
public class CommunityFragment extends Fragment implements PostAdapter.Listener {
    private CommunityViewModel vm;
    private PostAdapter adapter;
    private SwipeRefreshLayout refresh;
    private TextView empty, banner;
    private View gate, list, composer;
    private ChipGroup topics;
    private ExtendedFloatingActionButton write;
    private String topicsKey = "";
    private boolean stale;

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_community, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        vm = new ViewModelProvider(this).get(CommunityViewModel.class);
        refresh = v.findViewById(R.id.cmRefresh);
        empty = v.findViewById(R.id.cmEmpty);
        banner = v.findViewById(R.id.cmBanner);
        gate = v.findViewById(R.id.cmGate);
        composer = v.findViewById(R.id.cmComposer);
        topics = v.findViewById(R.id.cmTopics);
        write = v.findViewById(R.id.cmWrite);
        RecyclerView rv = v.findViewById(R.id.cmList);
        list = refresh;
        adapter = new PostAdapter(this, false);
        LinearLayoutManager lm = new LinearLayoutManager(requireContext());
        rv.setLayoutManager(lm);
        rv.setAdapter(adapter);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView r, int dx, int dy) {
                if (dy > 0 && lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 4) vm.loadMore();
                if (dy > 8) write.shrink(); else if (dy < -8) write.extend();
            }
        });
        refresh.setOnRefreshListener(() -> { vm.loadStatus(); vm.refresh(); });
        v.findViewById(R.id.cmGateButton).setOnClickListener(b -> showRules());
        v.findViewById(R.id.cmBtnSaved).setOnClickListener(b -> open(CommunityListActivity.saved(requireContext())));
        v.findViewById(R.id.cmBtnMine).setOnClickListener(b -> open(CommunityListActivity.mine(requireContext())));
        v.findViewById(R.id.cmBtnMenu).setOnClickListener(this::menu);
        write.setOnClickListener(b -> {
            CommunityModels.Status s = status();
            if (s != null && s.restricted("no_post")) {
                Toast.makeText(requireContext(), R.string.cm_restricted_no_post, Toast.LENGTH_LONG).show();
                return;
            }
            open(ComposePostActivity.create(requireContext(), null));
        });

        v.findViewById(R.id.cmComposePrompt).setOnClickListener(b -> write.performClick());

        vm.status().observe(getViewLifecycleOwner(), this::renderStatus);
        vm.posts().observe(getViewLifecycleOwner(), this::renderPosts);
        vm.loading().observe(getViewLifecycleOwner(), r -> {
            refresh.setRefreshing(r != null && r.isLoading() && adapter.getItemCount() == 0);
            if (r != null && r.error != null && r.error.httpStatus == 403 && r.error.is("RULES_NOT_ACCEPTED")) vm.loadStatus();
            else if (r != null && r.error != null && adapter.getItemCount() == 0) {
                empty.setText(r.error.message);
                empty.setVisibility(View.VISIBLE);
            }
        });
        vm.message().observe(getViewLifecycleOwner(), e -> {
            String key = e.getIfNotHandled();
            if (key != null) Toast.makeText(requireContext(), CommunityUi.message(requireContext(), key), Toast.LENGTH_SHORT).show();
        });
        vm.error().observe(getViewLifecycleOwner(), e -> CommunityUi.error(requireActivity(), e.getIfNotHandled()));
        com.example.nutrisnap.data.CommunityChanges.version().observe(getViewLifecycleOwner(), version -> {
            if (vm.onCommunityChanged(version)) stale = false;
        });
        if (vm.status().getValue() == null) vm.loadStatus();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && vm != null && getView() != null) { vm.loadStatus(); stale = false; vm.refresh(); }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (stale && !isHidden()) { stale = false; vm.loadStatus(); vm.refresh(); }
    }

    private void open(android.content.Intent i) {
        stale = true;
        startActivity(i);
    }

    @Nullable private CommunityModels.Status status() {
        Resource<CommunityModels.Status> r = vm.status().getValue();
        return r == null ? null : r.data;
    }

    private void renderStatus(Resource<CommunityModels.Status> r) {
        if (r == null) return;
        if (r.error != null && r.data == null) {
            refresh.setRefreshing(false);
            empty.setText(r.error.message);
            empty.setVisibility(View.VISIBLE);
            CommunityUi.error(requireActivity(), r.error.httpStatus == 401 ? r.error : null);
            return;
        }
        CommunityModels.Status s = r.data;
        if (s == null) return;
        boolean ok = s.accepted;
        gate.setVisibility(ok ? View.GONE : View.VISIBLE);
        list.setVisibility(ok ? View.VISIBLE : View.GONE);
        topics.setVisibility(ok ? View.VISIBLE : View.GONE);
        write.setVisibility(ok ? View.VISIBLE : View.GONE);
        composer.setVisibility(ok ? View.VISIBLE : View.GONE);
        if (!ok) {
            ((TextView) gate.findViewById(R.id.cmGateText)).setText(
                    s.rules != null && s.rules.version > 1 ? R.string.cm_rules_updated : R.string.cm_rules_needed);
            return;
        }
        buildTopics(s.topics);
        StringBuilder note = new StringBuilder();
        for (CommunityModels.Restriction x : s.restrictions) {
            if (note.length() > 0) note.append("\n\n");
            note.append(CommunityUi.restriction(requireContext(), x));
        }
        banner.setText(note);
        banner.setVisibility(note.length() > 0 ? View.VISIBLE : View.GONE);
        banner.setOnClickListener(s.restrictions.isEmpty() ? null : b -> appealRestriction(s));
        if (adapter.getItemCount() == 0 && !Boolean.TRUE.equals(isLoading())) vm.refresh();
    }

    @Nullable private Boolean isLoading() {
        Resource<Boolean> l = vm.loading().getValue();
        return l != null && l.isLoading();
    }

    private void appealRestriction(CommunityModels.Status s) {
        for (CommunityModels.Restriction r : s.restrictions) {
            if (!"warning".equals(r.kind) && !"open".equals(r.appeal)) {
                CommunityUi.appeal(requireContext(), reason -> vm.appeal("restriction", r.id, reason));
                return;
            }
        }
    }

    private void buildTopics(List<CommunityModels.Topic> list) {
        StringBuilder key = new StringBuilder();
        for (CommunityModels.Topic t : list) key.append(t.id).append(':').append(CommunityTopics.label(requireContext(), t.name)).append(';');
        if (key.toString().equals(topicsKey)) return;
        topicsKey = key.toString();
        topics.removeAllViews();
        addChip(null, getString(R.string.cm_all_topics));
        for (CommunityModels.Topic t : list) addChip(t.id, CommunityTopics.label(requireContext(), t.name));
    }

    private void addChip(@Nullable Integer id, String label) {
        Chip chip = (Chip) getLayoutInflater().inflate(R.layout.chip_community_topic, topics, false);
        chip.setText(label);
        chip.setId(View.generateViewId());
        chip.setChecked(id == null ? vm.topic == null : id.equals(vm.topic));
        chip.setOnClickListener(b -> { if (id == null ? vm.topic != null : !id.equals(vm.topic)) vm.setTopic(id); chip.setChecked(true); });
        topics.addView(chip);
    }

    private void renderPosts(List<Post> posts) {
        adapter.submitList(posts);
        boolean none = posts == null || posts.isEmpty();
        Resource<Boolean> l = vm.loading().getValue();
        boolean loading = l != null && l.isLoading();
        empty.setText(R.string.cm_empty_feed);
        empty.setVisibility(none && !loading ? View.VISIBLE : View.GONE);
        if (!loading) refresh.setRefreshing(false);
    }

    private void showRules() {
        CommunityModels.Status s = status();
        if (s == null) { vm.loadStatus(); return; }
        CommunityUi.rules(requireContext(), s, vm::acceptRules);
    }

    private void menu(View anchor) {
        PopupMenu m = new PopupMenu(requireContext(), anchor);
        m.getMenu().add(0, 1, 0, R.string.cm_my_posts);
        m.getMenu().add(0, 2, 1, R.string.cm_saved);
        m.getMenu().add(0, 3, 2, R.string.cm_blocked);
        m.getMenu().add(0, 4, 3, R.string.cm_rules);
        m.setOnMenuItemClickListener(i -> {
            switch (i.getItemId()) {
                case 1: open(CommunityListActivity.mine(requireContext())); break;
                case 2: open(CommunityListActivity.saved(requireContext())); break;
                case 3: open(CommunityListActivity.blocked(requireContext())); break;
                default: CommunityUi.showRulesOnly(requireContext(), status());
            }
            return true;
        });
        CommunityUi.actions(requireContext(), R.string.cm_design_manage, m);
    }

    // ---------- PostAdapter.Listener ----------
    @Override public void open(Post p) { open(PostDetailActivity.intent(requireContext(), p.id)); }
    @Override public void author(Post p) { open(CommunityListActivity.author(requireContext(), p.authorId, p.authorName)); }
    @Override public void like(Post p) { vm.toggleLike(p); }
    @Override public void save(Post p) { vm.toggleSave(p); }
    @Override public void more(Post p, View anchor) { stale = p.mine; PostMenu.show(requireActivity(), p, anchor, PostMenu.of(vm)); }
}
