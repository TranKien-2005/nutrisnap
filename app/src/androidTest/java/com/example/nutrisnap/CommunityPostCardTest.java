package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.ui.community.PostAdapter;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Thẻ bài cộng đồng: mọi nút đều gọi đúng hành động; bài chưa công khai không cho thích/lưu. */
@RunWith(AndroidJUnit4.class)
public class CommunityPostCardTest {

    private static CommunityModels.Post post(String status, boolean mine) {
        CommunityModels.Post p = new CommunityModels.Post();
        p.id = 7;
        p.authorId = "u";
        p.authorName = "Minh";
        p.content = "Canh chua cá lóc";
        p.status = status;
        p.mine = mine;
        p.createdAt = "2026-11-08T12:00:00+07:00";
        p.publishedAt = "2026-11-08T12:00:00+07:00";
        return p;
    }

    private static final class Recorder implements PostAdapter.Listener {
        final List<String> calls = new ArrayList<>();
        @Override public void open(CommunityModels.Post p) { calls.add("open"); }
        @Override public void author(CommunityModels.Post p) { calls.add("author"); }
        @Override public void like(CommunityModels.Post p) { calls.add("like"); }
        @Override public void save(CommunityModels.Post p) { calls.add("save"); }
        @Override public void more(CommunityModels.Post p, View anchor) { calls.add("more"); }
    }

    private static View bind(PostAdapter adapter, CommunityModels.Post p) {
        Context c = new ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme_NutriSnap);
        FrameLayout parent = new FrameLayout(c);
        PostAdapter.Holder h = adapter.onCreateViewHolder(parent, 0);
        adapter.submitList(Collections.singletonList(p));
        adapter.onBindViewHolder(h, 0);
        return h.itemView;
    }

    @Test public void everyButtonCallsItsAction() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Recorder r = new Recorder();
            View v = bind(new PostAdapter(r, false), post(null, false));
            v.findViewById(R.id.cmLike).performClick();
            v.findViewById(R.id.cmSave).performClick();
            v.findViewById(R.id.cmComment).performClick();
            v.findViewById(R.id.cmAuthorRow).performClick();
            v.findViewById(R.id.cmMore).performClick();
            v.performClick();
            assertEquals(java.util.Arrays.asList("like", "save", "open", "author", "more", "open"), r.calls);
            assertEquals(View.GONE, v.findViewById(R.id.cmStatus).getVisibility());
        });
    }

    @Test public void blockedOwnPostShowsStatusAndDisablesInteractions() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            CommunityModels.Post p = post("blocked", true);
            p.statusReason = "Xúc phạm ngoại hình";
            View v = bind(new PostAdapter(new Recorder(), false), p);
            assertEquals(View.VISIBLE, v.findViewById(R.id.cmStatus).getVisibility());
            assertTrue(((android.widget.TextView) v.findViewById(R.id.cmStatusNote)).getText().toString().contains("Xúc phạm ngoại hình"));
            assertFalse(v.findViewById(R.id.cmLike).isEnabled());
            assertFalse(v.findViewById(R.id.cmSave).isEnabled());
        });
    }
}
