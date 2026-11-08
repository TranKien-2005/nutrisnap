package com.example.nutrisnap.ui.community;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.view.Menu;
import android.view.View;
import android.widget.PopupMenu;

import com.example.nutrisnap.R;
import com.example.nutrisnap.data.model.CommunityModels.Post;
import com.example.nutrisnap.utils.CommunityFormat;
import com.example.nutrisnap.viewmodel.CommunityViewModel;
import com.example.nutrisnap.viewmodel.PostViewModel;

/** Menu "⋮" của một bài. Thao tác ghi đi qua ViewModel của màn đang mở. */
final class PostMenu {
    private PostMenu() { }

    interface Actions {
        void delete(Post p);
        void appeal(Post p, String reason);
        void report(Post p, String reason, String detail);
        void block(Post p);
    }

    static Actions of(CommunityViewModel vm) {
        return new Actions() {
            @Override public void delete(Post p) { vm.delete(p); }
            @Override public void appeal(Post p, String reason) { vm.appeal("post", p.id, reason); }
            @Override public void report(Post p, String reason, String detail) { vm.report("post", String.valueOf(p.id), reason, detail); }
            @Override public void block(Post p) { vm.block(p.authorId, true); }
        };
    }

    static Actions of(PostViewModel vm) {
        return new Actions() {
            @Override public void delete(Post p) { vm.deletePost(); }
            @Override public void appeal(Post p, String reason) { vm.appeal("post", p.id, reason); }
            @Override public void report(Post p, String reason, String detail) { vm.report("post", String.valueOf(p.id), reason, detail); }
            @Override public void block(Post p) { vm.block(p.authorId); }
        };
    }

    static void show(Activity a, Post p, View anchor, Actions actions) {
        PopupMenu menu = new PopupMenu(a, anchor);
        Menu m = menu.getMenu();
        if (p.mine) {
            if (CommunityFormat.canEdit(p)) m.add(0, 1, 0, R.string.cm_edit);
            if (CommunityFormat.canAppeal(p)) m.add(0, 3, 1, R.string.cm_appeal);
            m.add(0, 2, 2, R.string.cm_delete);
        } else {
            m.add(0, 4, 0, R.string.cm_view_profile);
            m.add(0, 5, 1, R.string.cm_report);
            m.add(0, 6, 2, a.getString(R.string.cm_block_user, p.authorName));
        }
        if (p.content != null && !p.content.isEmpty()) m.add(0, 7, 3, R.string.cm_copy_text);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: a.startActivity(ComposePostActivity.edit(a, p)); break;
                case 2: CommunityUi.confirm(a, a.getString(R.string.cm_delete_confirm), R.string.cm_delete, () -> actions.delete(p)); break;
                case 3: CommunityUi.appeal(a, reason -> actions.appeal(p, reason)); break;
                case 4: a.startActivity(CommunityListActivity.author(a, p.authorId, p.authorName)); break;
                case 5: CommunityUi.report(a, (reason, detail) -> actions.report(p, reason, detail)); break;
                case 6: CommunityUi.confirm(a, a.getString(R.string.cm_block_confirm, p.authorName), R.string.cm_block_user_short,
                        () -> actions.block(p)); break;
                case 7:
                    ClipboardManager cb = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cb != null) cb.setPrimaryClip(ClipData.newPlainText("post", p.content));
                    break;
                default: return false;
            }
            return true;
        });
        CommunityUi.actions(a, R.string.cm_design_actions, menu);
    }

    static Intent open(Activity a, Post p) { return PostDetailActivity.intent(a, p.id); }
}
