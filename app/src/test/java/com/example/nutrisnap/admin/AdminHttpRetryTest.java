package com.example.nutrisnap.admin;

import com.example.nutrisnap.data.remote.ApiClient;
import org.junit.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import static org.junit.Assert.*;

/**
 * Tái hiện lỗi sau TOTP: kết nối keep-alive của lần gọi /admin/me trước bị server đóng khi người dùng nhập mã,
 * lần gọi lại dùng kết nối chết trong pool. GET được gửi lại một lần; POST không bao giờ tự gửi lại.
 */
public class AdminHttpRetryTest {
    private ServerSocket server;
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final ExecutorService pool = Executors.newCachedThreadPool();

    /** Mỗi kết nối chỉ trả lời một request (giữ keep-alive) rồi đóng, giống server hết thời gian nhàn rỗi. */
    @Before public void start() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        pool.execute(() -> {
            while (!server.isClosed()) {
                try {
                    Socket socket = server.accept();
                    pool.execute(() -> serveOnce(socket));
                } catch (IOException ignored) { return; }
            }
        });
    }

    private void serveOnce(Socket socket) {
        try (Socket s = socket) {
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line == null) return;
            requests.add(line.split(" ")[0]);
            int length = 0;
            for (String h; (h = in.readLine()) != null && !h.isEmpty(); )
                if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(h.substring(15).trim());
            for (int i = 0; i < length; i++) in.read();
            OutputStream out = s.getOutputStream();
            out.write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\n{}"
                    .getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException ignored) { }
    }

    @After public void stop() throws IOException { server.close(); pool.shutdownNow(); }

    private String url() { return "http://127.0.0.1:" + server.getLocalPort() + "/admin/me"; }

    private Response call(OkHttpClient client, Request request) throws IOException {
        return client.newCall(request).execute();
    }

    @Test public void getAfterServerClosedPooledConnectionSucceeds() throws Exception {
        OkHttpClient client = ApiClient.adminHttpClient();
        try (Response first = call(client, new Request.Builder().url(url()).build())) { assertEquals(200, first.code()); }
        Thread.sleep(300);   // server đã đóng kết nối nhưng pool phía client vẫn giữ
        try (Response second = call(client, new Request.Builder().url(url()).build())) {
            assertEquals(200, second.code());
        }
        assertEquals(Arrays.asList("GET", "GET"), requests);
    }

    @Test public void postOnDeadPooledConnectionIsNeverResent() throws Exception {
        OkHttpClient client = ApiClient.adminHttpClient();
        try (Response first = call(client, new Request.Builder().url(url()).build())) { assertEquals(200, first.code()); }
        Thread.sleep(300);
        Request post = new Request.Builder().url(url())
                .post(RequestBody.create("{}", MediaType.get("application/json"))).build();
        try (Response r = call(client, post)) {
            // OkHttp tự kiểm tra sức khỏe kết nối trước request không phải GET; nếu POST đi được thì đúng một lần.
            assertEquals(200, r.code());
        } catch (IOException expected) {
            // Hoặc báo lỗi cho người dùng bấm thử lại; không tự gửi lại.
        }
        long posts = requests.stream().filter("POST"::equals).count();
        assertTrue("POST không được gửi quá một lần", posts <= 1);
    }
}
