package com.example.nutrisnap;

import android.content.Context;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;
import android.widget.FrameLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.ui.community.CommunityTopics;
import com.example.nutrisnap.ui.community.PostAdapter;
import com.google.android.material.chip.Chip;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Collections;
import java.util.Locale;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class CommunityTopicsTest {
    private Context context(String language) {
        Context base = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(Locale.forLanguageTag(language));
        return new ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_NutriSnap);
    }
    @Test public void allDefaultTopicsFollowLanguageAndCustomNameIsPreserved() {
        Context en = context("en"), vi = context("vi");
        String[] names = {"Bữa ăn hằng ngày", "Công thức", "Kinh nghiệm", "Hỏi đáp", "Thành quả"};
        String[] labels = {"Daily meals", "Recipes", "Experiences", "Questions and answers", "Progress"};
        for (int i=0; i<names.length; i++) {
            assertEquals(labels[i], CommunityTopics.label(en, names[i]));
            assertEquals(names[i], CommunityTopics.label(vi, names[i]));
        }
        assertEquals("Món nhà mình", CommunityTopics.label(en, "Món nhà mình"));
    }
    @Test public void postCardShowsLocalizedTopicWithIcon() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            PostAdapter.Listener listener = new PostAdapter.Listener() {
                public void open(CommunityModels.Post p) { }
                public void author(CommunityModels.Post p) { }
                public void like(CommunityModels.Post p) { }
                public void save(CommunityModels.Post p) { }
                public void more(CommunityModels.Post p, android.view.View anchor) { }
            };
            PostAdapter adapter = new PostAdapter(listener, false);
            CommunityModels.Post p = new CommunityModels.Post();
            p.id=1; p.authorName="Tester"; p.topic="Công thức"; p.content="Test";
            p.createdAt="2026-11-08T12:00:00+07:00";
            PostAdapter.Holder holder=adapter.onCreateViewHolder(new FrameLayout(context("en")),0);
            adapter.submitList(Collections.singletonList(p));
            adapter.onBindViewHolder(holder,0);
            Chip chip = holder.itemView.findViewById(R.id.cmTopic);
            assertEquals("Recipes", chip.getText().toString());
            assertNotNull(chip.getChipIcon());
            assertEquals(android.view.View.VISIBLE, chip.getVisibility());
        });
    }
}
