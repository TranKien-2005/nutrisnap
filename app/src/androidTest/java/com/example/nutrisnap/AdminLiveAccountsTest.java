package com.example.nutrisnap;

import android.app.Instrumentation;
import android.os.ParcelFileDescriptor;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.nutrisnap.data.model.TokenResponse;
import com.example.nutrisnap.data.remote.ApiClient;
import com.example.nutrisnap.data.remote.admin.AdminMemory;
import com.example.nutrisnap.ui.admin.AdminActivity;
import com.example.nutrisnap.ui.main.MainShellActivity;
import com.google.gson.*;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

/** Chỉ script nghiệm thu cung cấp 5 JWT tạm qua file shell, tuyệt đối không qua Git/CLI args. */
@RunWith(AndroidJUnit4.class)
public class AdminLiveAccountsTest {
    @Test public void fiveRealAccountsUseServerPermissionsInApp() throws Exception {
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();
        Assume.assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("gd9bLive")));
        assertEquals("http://127.0.0.1:8000/",BuildConfig.BASE_URL);
        JsonArray sessions;
        try(ParcelFileDescriptor output=inst.getUiAutomation().executeShellCommand("cat /data/local/tmp/nutrisnap-gd9b-test-sessions.json");
            InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(output);
            ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[8192]; int count;
            while((count=in.read(buffer))!=-1) bytes.write(buffer,0,count);
            sessions=JsonParser.parseString(bytes.toString(StandardCharsets.UTF_8.name())).getAsJsonArray();
        }
        assertEquals(5,sessions.size());
        for(JsonElement element:sessions) {
            JsonObject fixture=element.getAsJsonObject(); String role=fixture.get("role").getAsString();
            TokenResponse token=ApiClient.GSON.fromJson(fixture.get("session"),TokenResponse.class);
            inst.runOnMainSync(() -> { ServiceLocator.session().clear(); ServiceLocator.session().saveSession(token); AdminMemory.loginVerified=true; });
            Instrumentation.ActivityMonitor monitor=null;
            if(role.equals("user")) monitor=inst.addMonitor(MainShellActivity.class.getName(),new Instrumentation.ActivityResult(0,null),true);
            try(ActivityScenario<AdminActivity> screen=ActivityScenario.launch(AdminActivity.class)) {
                if(role.equals("user")) {
                    long deadline=System.currentTimeMillis()+45000;
                    while(monitor.getHits()==0 && System.currentTimeMillis()<deadline) Thread.sleep(100);
                    assertEquals("Người dùng thường phải bị đưa về phần người dùng",1,monitor.getHits());
                } else {
                    AtomicBoolean visible=new AtomicBoolean(); long deadline=System.currentTimeMillis()+45000;
                    while(!visible.get() && System.currentTimeMillis()<deadline) {
                        screen.onActivity(a -> visible.set(a.findViewById(R.id.adminContent).getVisibility()==View.VISIBLE)); Thread.sleep(100);
                    }
                    assertTrue("Phải mở được quản trị khi server cấp quyền",visible.get());
                    screen.onActivity(a -> {
                        List<String> labels=new ArrayList<>();
                        android.view.Menu menu=((com.google.android.material.bottomnavigation.BottomNavigationView)a.findViewById(R.id.adminNav)).getMenu();
                        for(int i=0;i<menu.size();i++) labels.add(menu.getItem(i).getTitle().toString());
                        List<String> expected=role.equals("support") ? Arrays.asList("Tổng quan","Người dùng")
                                : role.equals("content_admin") ? Arrays.asList("Tổng quan","Món ăn")
                                : Arrays.asList("Tổng quan","Món ăn","Người dùng","Nhật ký");
                        assertEquals(expected,labels);
                    });
                }
            } finally { if(monitor!=null) inst.removeMonitor(monitor); }
        }
        inst.runOnMainSync(() -> ServiceLocator.session().clear());
    }
}
