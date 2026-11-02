package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.example.nutrisnap.utils.HomeNotice;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class HomeNoticeTest {

    private static HomeNotice item(String kind, boolean pinned) {
        return new HomeNotice(kind, kind, HomeNotice.Action.NONE, pinned);
    }

    @Test
    public void eachOpenShowsTheNextItem() {
        List<HomeNotice> items = Arrays.asList(item("a", false), item("b", false), item("c", false));
        assertEquals("a", HomeNotice.pick(items, 0, null).kind);
        assertEquals("b", HomeNotice.pick(items, 1, null).kind);
        assertEquals("a", HomeNotice.pick(items, 3, null).kind);
    }

    @Test
    public void pinnedAlwaysComesFirst() {
        List<HomeNotice> items = Arrays.asList(item("a", false), item("unread", true));
        assertEquals("unread", HomeNotice.pick(items, 0, "a").kind);
    }

    @Test
    public void sameOpenKeepsCurrentItemWhileItStillApplies() {
        List<HomeNotice> items = Arrays.asList(item("a", false), item("b", false));
        assertEquals("b", HomeNotice.pick(items, 0, "b").kind);
        assertEquals("a", HomeNotice.pick(items, 0, "gone").kind);
    }

    @Test
    public void emptyListShowsNothing() {
        assertNull(HomeNotice.pick(Collections.emptyList(), 5, null));
    }
}
