package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.utils.CommunityFormat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;

/** Thẻ bài cộng đồng. full = màn chi tiết (không cắt nội dung, không bấm mở bài). */
public class PostAdapter extends ListAdapter<Post, PostAdapter.Holder> {

    public interface Listener {
        void open(Post p);
        void author(Post p);
        void like(Post p);
        void save(Post p);
        void more(Post p, View anchor);
    }

    private final Listener listener;
    private final boolean full;

    public PostAdapter(Listener listener, boolean full) {
        super(DIFF);
        this.listener = listener;
        this.full = full;
    }

    private static final DiffUtil.ItemCallback<Post> DIFF = new DiffUtil.ItemCallback<Post>() {
        @Override public boolean areItemsTheSame(@NonNull Post a, @NonNull Post b) { return a.id == b.id; }
        @Override public boolean areContentsTheSame(@NonNull Post a, @NonNull Post b) {
            return ApiClient.GSON.toJson(a).equals(ApiClient.GSON.toJson(b));
        }
    };

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_community_post, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) { bind(h, getItem(position), listener, full); }

    static void bind(Holder h, Post p, Listener l, boolean full) {
        Context c = h.itemView.getContext();
        String name = p.mine ? p.authorName + " · " + c.getString(R.string.cm_you) : p.authorName;
        h.author.setText(name);
        h.avatarView.setContentDescription(c.getString(R.string.cm_author_avatar, p.authorName));
        CommunityUi.avatar(h.avatarView, p.authorAvatar);
        String when = CommunityUi.time(c, p.publishedAt != null ? p.publishedAt : p.createdAt);
        h.meta.setText(when);
        h.topic.setVisibility(p.topic == null || p.topic.isEmpty() ? View.GONE : View.VISIBLE);
        if (h.topic.getVisibility() == View.VISIBLE) CommunityTopics.bind(h.topic, p.topic, false);
        h.authorRow.setOnClickListener(v -> l.author(p));

        // Trạng thái chỉ hiện với bài của chính mình chưa/không còn công khai, hoặc bản sửa đang kiểm tra.
        String status = p.shownStatus();
        String edit = p.editStatusValue();
        StringBuilder note = new StringBuilder();
        if (p.mine && !CommunityModels.PUBLISHED.equals(status)) {
            CommunityUi.badge(h.status, status);
            if (CommunityModels.PENDING.equals(status)) note.append(c.getString(R.string.cm_status_pending_hint));
            else if (CommunityModels.REVIEW.equals(status)) note.append(c.getString(R.string.cm_status_review_hint));
            if (p.statusReason != null && !CommunityModels.REVIEW.equals(status))
                note.append(c.getString(R.string.cm_status_reason, p.statusReason));
        } else if (p.mine && edit != null) {
            CommunityUi.badge(h.status, CommunityModels.PUBLISHED);
            if (CommunityModels.PENDING.equals(edit)) note.append(c.getString(R.string.cm_edit_pending));
            else if (CommunityModels.REVIEW.equals(edit)) note.append(c.getString(R.string.cm_edit_review));
            else if (CommunityModels.BLOCKED.equals(edit)) note.append(c.getString(R.string.cm_edit_blocked,
                    p.editReason() == null ? "" : p.editReason()));
        } else {
            h.status.setVisibility(View.GONE);
        }
        String appeal = p.mine ? CommunityUi.appealLabel(c, p.appealStatus()) : null;
        if (appeal != null) note.append(note.length() > 0 ? "\n" : "").append(appeal);
        h.statusNote.setText(note);
        h.statusNote.setVisibility(note.length() > 0 ? View.VISIBLE : View.GONE);

        h.content.setText(p.content);
        h.content.setVisibility(p.content == null || p.content.isEmpty() ? View.GONE : View.VISIBLE);
        h.content.setMaxLines(full ? Integer.MAX_VALUE : 8);
        h.content.setTextIsSelectable(full);
        CommunityUi.images(h.images, p.images);

        String mealTitle = CommunityUi.mealTitle(c, p.meal);
        if (mealTitle != null) {
            h.meal.setVisibility(View.VISIBLE);
            h.mealTitle.setText(mealTitle);
            String body = CommunityUi.mealBody(c, p.meal);
            h.mealBody.setText(body);
            h.mealBody.setVisibility(body.isEmpty() ? View.GONE : View.VISIBLE);
        } else h.meal.setVisibility(View.GONE);

        boolean live = CommunityModels.PUBLISHED.equals(status);
        h.like.setText(CommunityFormat.count(p.likeCount));
        h.like.setIconResource(p.liked ? R.drawable.ic_heart_fill : R.drawable.ic_heart);
        h.like.setContentDescription((p.liked ? c.getString(R.string.cm_unlike) : c.getString(R.string.cm_like))
                + ", " + c.getString(R.string.cm_likes_count, CommunityFormat.count(p.likeCount)));
        h.like.setIconTintResource(p.liked ? R.color.persimmon : R.color.ns_on_surface_variant);
        h.like.setEnabled(live);
        h.like.setOnClickListener(v -> l.like(p));
        h.comment.setText(CommunityFormat.count(p.commentCount));
        h.comment.setContentDescription(c.getString(R.string.cm_comments_count, CommunityFormat.count(p.commentCount)));
        h.comment.setOnClickListener(v -> l.open(p));
        h.save.setImageResource(p.saved ? R.drawable.ic_bookmark_fill : R.drawable.ic_bookmark);
        h.save.setContentDescription(c.getString(p.saved ? R.string.cm_unsave : R.string.cm_save));
        h.save.setEnabled(live);
        h.save.setVisibility(live ? View.VISIBLE : View.INVISIBLE);
        h.save.setOnClickListener(v -> l.save(p));
        h.more.setOnClickListener(v -> l.more(p, v));
        h.itemView.setOnClickListener(full ? null : v -> l.open(p));
        h.itemView.setClickable(!full);
    }

    public static class Holder extends RecyclerView.ViewHolder {
        final View authorRow;
        final ImageView avatarView;
        final TextView author, meta, status, statusNote, content, mealTitle, mealBody;
        final Chip topic;
        final LinearLayout images, meal;
        final MaterialButton like, comment;
        final ImageButton save, more;

        Holder(View v) {
            super(v);
            authorRow = v.findViewById(R.id.cmAuthorRow);
            avatarView = v.findViewById(R.id.cmAvatar);
            author = v.findViewById(R.id.cmAuthor);
            meta = v.findViewById(R.id.cmMeta);
            topic = v.findViewById(R.id.cmTopic);
            status = v.findViewById(R.id.cmStatus);
            statusNote = v.findViewById(R.id.cmStatusNote);
            content = v.findViewById(R.id.cmContent);
            images = v.findViewById(R.id.cmImages);
            meal = v.findViewById(R.id.cmMeal);
            mealTitle = v.findViewById(R.id.cmMealTitle);
            mealBody = v.findViewById(R.id.cmMealBody);
            like = v.findViewById(R.id.cmLike);
            comment = v.findViewById(R.id.cmComment);
            save = v.findViewById(R.id.cmSave);
            more = v.findViewById(R.id.cmMore);
        }
    }
}
