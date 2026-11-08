package com.example.nutrisnap;

import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import com.example.nutrisnap.data.CommunityChanges;
import com.example.nutrisnap.data.model.CommunityModels;
import com.example.nutrisnap.data.remote.ApiCall;
import com.example.nutrisnap.data.repository.CommunityRepository;
import com.example.nutrisnap.utils.Resource;
import com.example.nutrisnap.viewmodel.CommunityViewModel;
import org.junit.Rule;
import org.junit.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

public class CommunityRefreshTest {
    @Rule public InstantTaskExecutorRule main = new InstantTaskExecutorRule();
    static class Repository extends CommunityRepository {
        final List<ApiCall.Listener<CommunityModels.FeedPage>> pending = new ArrayList<>();
        Integer topic;
        Repository() { super(null); }
        @Override public void feed(Integer topic, CommunityModels.Cursor cursor, ApiCall.Listener<CommunityModels.FeedPage> l) {
            this.topic = topic; pending.add(l);
        }
        void complete(int index, long id) {
            CommunityModels.Post p = new CommunityModels.Post(); p.id = id;
            CommunityModels.FeedPage page = new CommunityModels.FeedPage();
            page.items = Collections.singletonList(p);
            pending.get(index).onResult(Resource.success(page));
        }
    }
    @Test public void postedFromAnotherScreenRefreshesWithoutPullingAndKeepsOldListWhileLoading() {
        Repository repo = new Repository();
        CommunityViewModel vm = new CommunityViewModel(repo);
        vm.refresh(); repo.complete(0, 1);
        long old = CommunityChanges.current();
        assertFalse(vm.onCommunityChanged(old));
        CommunityChanges.notifyChanged();
        assertTrue(vm.onCommunityChanged(CommunityChanges.current()));
        assertEquals(2, repo.pending.size());
        assertEquals(1, vm.posts().getValue().get(0).id);
        repo.complete(1, 2);
        assertEquals(1, vm.posts().getValue().size());
        assertEquals(2, vm.posts().getValue().get(0).id);
        assertFalse(vm.onCommunityChanged(CommunityChanges.current()));
    }
    @Test public void lateResponseCannotReplaceNewlyRefreshedFeed() {
        Repository repo = new Repository();
        CommunityViewModel vm = new CommunityViewModel(repo);
        vm.refresh();
        CommunityChanges.notifyChanged(); vm.onCommunityChanged(CommunityChanges.current());
        repo.complete(1, 2); repo.complete(0, 1);
        assertEquals(2, vm.posts().getValue().get(0).id);
    }
    @Test public void automaticRefreshKeepsSelectedTopic() {
        Repository repo = new Repository();
        CommunityViewModel vm = new CommunityViewModel(repo);
        vm.setTopic(4); repo.complete(0, 1);
        CommunityChanges.notifyChanged(); vm.onCommunityChanged(CommunityChanges.current());
        assertEquals(Integer.valueOf(4), repo.topic);
        repo.complete(1, 2);
        assertEquals(2, vm.posts().getValue().get(0).id);
    }
}
