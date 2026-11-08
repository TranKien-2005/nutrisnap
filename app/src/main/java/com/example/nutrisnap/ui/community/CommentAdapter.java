package com.example.nutrisnap.ui.community;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.model.CommunityModels.Comment;
import com.example.nutrisnap.data.remote.ApiClient;

/** Bình luận một cấp. Bình luận của mình chưa hiển thị công khai có ghi chú trạng thái và lý do. */
public class CommentAdapter extends ListAdapter<Comment, CommentAdapter.Holder> {

    public interface Listener {
        void author(Comment c);
        void more(Comment c, View anchor);
    }

    private final Listener listener;

    public CommentAdapter(Listener listener) {
        super(new DiffUtil.ItemCallback<Comment>() {
            @Override public boolean areItemsTheSame(@NonNull Comment a, @NonNull Comment b) { return a.id == b.id; }
            @Override public boolean areContentsTheSame(@NonNull Comment a, @NonNull Comment b) {
                return ApiClient.GSON.toJson(a).equals(ApiClient.GSON.toJson(b));
            }
        });
        this.listener = listener;
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_community_comment, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Comment m = getItem(position);
        Context c = h.itemView.getContext();
        h.author.setText(m.mine ? m.authorName + " · " + c.getString(R.string.cm_you) : m.authorName);
        h.author.setOnClickListener(v -> listener.author(m));
        CommunityUi.avatar(h.avatar, m.authorAvatar);
        h.content.setText(m.content);
        h.time.setText(CommunityUi.time(c, m.createdAt));
        String note = null;
        String reason = m.statusReason == null ? "" : m.statusReason;
        if (CommunityModels.PENDING.equals(m.status)) note = c.getString(R.string.cm_comment_pending);
        else if (CommunityModels.REVIEW.equals(m.status)) note = c.getString(R.string.cm_comment_review);
        else if (CommunityModels.BLOCKED.equals(m.status)) note = c.getString(R.string.cm_comment_blocked, reason);
        else if (CommunityModels.HIDDEN.equals(m.status)) note = c.getString(R.string.cm_comment_hidden, reason);
        String appeal = CommunityUi.appealLabel(c, m.appeal);
        if (note != null && appeal != null) note += "\n" + appeal;
        h.status.setText(note);
        h.status.setVisibility(note == null ? View.GONE : View.VISIBLE);
        h.itemView.setAlpha(CommunityModels.PUBLISHED.equals(m.status) ? 1f : 0.85f);
        h.more.setOnClickListener(v -> listener.more(m, v));
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ImageView avatar;
        final TextView author, content, status, time;
        final ImageButton more;

        Holder(View v) {
            super(v);
            avatar = v.findViewById(R.id.cmcAvatar);
            author = v.findViewById(R.id.cmcAuthor);
            content = v.findViewById(R.id.cmcContent);
            status = v.findViewById(R.id.cmcStatus);
            time = v.findViewById(R.id.cmcTime);
            more = v.findViewById(R.id.cmcMore);
        }
    }
}
