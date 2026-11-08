package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Comment;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.ui.common.BaseActivity;
import com.example.nutrisnap.utils.CommunityFormat;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.PostViewModel;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Collections;

/** Chi tiết bài (U24): nội dung đầy đủ, ảnh, bữa ăn, thích/lưu, bình luận một cấp kiểm tra AI trước khi hiện. */
public class PostDetailActivity extends BaseActivity implements PostAdapter.Listener, CommentAdapter.Listener {
    private static final String EXTRA_ID = "post_id";

    public static Intent intent(Context c, long id) { return new Intent(c, PostDetailActivity.class).putExtra(EXTRA_ID, id); }

    private PostViewModel vm;
    private PostAdapter postAdapter;
    private CommentAdapter commentAdapter;
    private HeaderAdapter commentsHeader;
    private TextInputLayout inputLayout;
    private TextInputEditText input;
    private SwipeRefreshLayout refresh;
    private TextView empty, composerNote;
    private boolean resumed;
    private boolean commentRestricted, sending;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_post_detail);
        CommunityUi.systemBars(this);
        vm = new ViewModelProvider(this).get(PostViewModel.class);
        vm.postId = getIntent().getLongExtra(EXTRA_ID, 0);
        MaterialToolbar bar = findViewById(R.id.toolbar);
        bar.setNavigationOnClickListener(v -> finish());
        refresh = findViewById(R.id.cmRefresh);
        empty = findViewById(R.id.cmEmpty);
        composerNote = findViewById(R.id.cmComposerNote);
        inputLayout = findViewById(R.id.cmCommentLayout);
        input = findViewById(R.id.cmCommentInput);
        RecyclerView rv = findViewById(R.id.cmList);
        postAdapter = new PostAdapter(this, true);
        commentAdapter = new CommentAdapter(this);
        commentsHeader = new HeaderAdapter();
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(new ConcatAdapter(new PaddedAdapter(postAdapter), commentsHeader, commentAdapter));
        refresh.setOnRefreshListener(vm::load);

        findViewById(R.id.cmSend).setOnClickListener(v -> send());
        findViewById(R.id.cmCancelEdit).setOnClickListener(v -> { vm.editingComment = 0; input.setText(""); renderEditing(); });

        vm.post().observe(this, this::renderPost);
        vm.comments().observe(this, r -> {
            if (r == null || r.data == null) return;
            commentAdapter.submitList(r.data.items);
            commentsHeader.set(r.data.items.isEmpty());
        });
        vm.sending().observe(this, s -> {
            boolean on = Boolean.TRUE.equals(s);
            sending = on;
            findViewById(R.id.cmSend).setVisibility(on ? View.INVISIBLE : View.VISIBLE);
            findViewById(R.id.cmSending).setVisibility(on ? View.VISIBLE : View.GONE);
            updateComposer();
        });
        vm.commented().observe(this, e -> {
            Resource<Comment> r = e.getIfNotHandled();
            if (r == null) return;
            if (r.error != null) { CommunityUi.error(this, r.error); return; }
            input.setText("");
            renderEditing();
            Comment c = r.data;
            if (c != null && CommunityModels.BLOCKED.equals(c.status))
                Toast.makeText(this, getString(R.string.cm_comment_blocked, c.statusReason == null ? "" : c.statusReason), Toast.LENGTH_LONG).show();
        });
        vm.message().observe(this, e -> {
            String key = e.getIfNotHandled();
            if (key == null) return;
            Toast.makeText(this, CommunityUi.message(this, key), Toast.LENGTH_SHORT).show();
            if ("deleted".equals(key) || "blocked".equals(key)) finish();
        });
        vm.error().observe(this, e -> CommunityUi.error(this, e.getIfNotHandled()));
        vm.status().observe(this, r -> {
            boolean blocked = r != null && r.data != null && r.data.restricted("no_comment");
            commentRestricted = blocked;
            composerNote.setText(blocked ? getString(R.string.cm_restricted_no_comment) : "");
            composerNote.setVisibility(blocked ? View.VISIBLE : View.GONE);
            updateComposer();
        });
        if (state == null) { vm.load(); vm.loadStatus(); }
        renderEditing();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (resumed) vm.load();      // quay lại từ màn sửa bài
        resumed = true;
    }

    private void renderPost(Resource<Post> r) {
        if (r == null) return;
        refresh.setRefreshing(r.isLoading());
        if (r.error != null && r.data == null) {
            empty.setText(r.error.httpStatus == 404 ? getString(R.string.cm_post_gone) : r.error.message);
            empty.setVisibility(View.VISIBLE);
            findViewById(R.id.cmComposer).setVisibility(View.GONE);
            return;
        }
        if (r.data == null) return;
        empty.setVisibility(View.GONE);
        postAdapter.submitList(Collections.singletonList(r.data));
        boolean live = CommunityModels.PUBLISHED.equals(r.data.shownStatus());
        findViewById(R.id.cmComposer).setVisibility(live ? View.VISIBLE : View.GONE);
    }

    private void send() {
        if (commentRestricted || sending) return;
        String text = input.getText() == null ? "" : input.getText().toString();
        if (!CommunityFormat.validComment(text)) { inputLayout.setError(getString(R.string.cm_comment_invalid)); return; }
        inputLayout.setError(null);
        vm.sendComment(text);
    }

    private void updateComposer() {
        boolean enabled = !commentRestricted && !sending;
        input.setEnabled(enabled);
        findViewById(R.id.cmSend).setEnabled(enabled);
        findViewById(R.id.cmSend).setAlpha(enabled ? 1f : 0.4f);
    }

    private void renderEditing() {
        findViewById(R.id.cmEditing).setVisibility(vm.editingComment != 0 ? View.VISIBLE : View.GONE);
    }

    // ---------- PostAdapter.Listener ----------
    @Override public void open(Post p) { }
    @Override public void author(Post p) { startActivity(CommunityListActivity.author(this, p.authorId, p.authorName)); }
    @Override public void like(Post p) { vm.toggleLike(); }
    @Override public void save(Post p) { vm.toggleSave(); }
    @Override public void more(Post p, View anchor) { PostMenu.show(this, p, anchor, PostMenu.of(vm)); }

    // ---------- CommentAdapter.Listener ----------
    @Override public void author(Comment c) { startActivity(CommunityListActivity.author(this, c.authorId, c.authorName)); }

    @Override
    public void more(Comment c, View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        Post post = vm.post().getValue() == null ? null : vm.post().getValue().data;
        boolean postMine = post != null && post.mine;
        if (c.mine && !CommunityModels.HIDDEN.equals(c.status)) menu.getMenu().add(0, 1, 0, R.string.cm_comment_edit);
        if (CommunityFormat.canAppealComment(c)) menu.getMenu().add(0, 4, 1, R.string.cm_appeal);
        if (c.mine || postMine) menu.getMenu().add(0, 2, 2, R.string.cm_comment_delete);
        if (!c.mine) menu.getMenu().add(0, 3, 3, R.string.cm_report);
        menu.setOnMenuItemClickListener(i -> {
            switch (i.getItemId()) {
                case 1:
                    vm.editingComment = c.id;
                    input.setText(c.content);
                    input.requestFocus();
                    renderEditing();
                    break;
                case 2: CommunityUi.confirm(this, getString(R.string.cm_comment_delete_confirm), R.string.cm_comment_delete,
                        () -> vm.deleteComment(c.id)); break;
                case 3: CommunityUi.report(this, (reason, detail) -> vm.report("comment", String.valueOf(c.id), reason, detail)); break;
                default: CommunityUi.appeal(this, reason -> vm.appeal("comment", c.id, reason));
            }
            return true;
        });
        CommunityUi.actions(this, R.string.cm_design_comment_actions, menu);
    }

    /** Thẻ bài trong RecyclerView không có padding ngang; bọc lại để lề khớp màn hình. */
    private static final class PaddedAdapter extends RecyclerView.Adapter<PostAdapter.Holder> {
        private final PostAdapter inner;
        PaddedAdapter(PostAdapter inner) {
            this.inner = inner;
            inner.registerAdapterDataObserver(new RecyclerView.AdapterDataObserver() {
                @Override public void onChanged() { notifyDataSetChanged(); }
                @Override public void onItemRangeChanged(int s, int n) { notifyItemRangeChanged(s, n); }
                @Override public void onItemRangeChanged(int s, int n, Object p) { notifyItemRangeChanged(s, n, p); }
                @Override public void onItemRangeInserted(int s, int n) { notifyItemRangeInserted(s, n); }
                @Override public void onItemRangeRemoved(int s, int n) { notifyItemRangeRemoved(s, n); }
            });
        }
        @Override public PostAdapter.Holder onCreateViewHolder(android.view.ViewGroup parent, int type) {
            PostAdapter.Holder h = inner.onCreateViewHolder(parent, type);
            RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) h.itemView.getLayoutParams();
            int m = CommunityUi.dp(parent.getContext(), 12);
            lp.setMarginStart(m);
            lp.setMarginEnd(m);
            return h;
        }
        @Override public void onBindViewHolder(PostAdapter.Holder h, int position) { inner.onBindViewHolder(h, position); }
        @Override public int getItemCount() { return inner.getItemCount(); }
    }

    /** Tiêu đề "Bình luận" và dòng trống khi chưa có bình luận. */
    private static final class HeaderAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private boolean none;
        void set(boolean none) { this.none = none; notifyItemChanged(0); }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(android.view.ViewGroup parent, int type) {
            TextView t = new TextView(parent.getContext());
            int p = CommunityUi.dp(parent.getContext(), 16);
            t.setPadding(p, CommunityUi.dp(parent.getContext(), 12), p, CommunityUi.dp(parent.getContext(), 4));
            androidx.core.view.ViewCompat.setAccessibilityHeading(t, true);
            t.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(t) { };
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder h, int position) {
            TextView t = (TextView) h.itemView;
            Context c = t.getContext();
            t.setText(none ? c.getString(R.string.cm_comments) + "\n" + c.getString(R.string.cm_no_comments) : c.getString(R.string.cm_comments));
            t.setTextAppearance(c, R.style.TextAppearance_NutriSnap_TitleSmall);
        }
        @Override public int getItemCount() { return 1; }
    }
}
