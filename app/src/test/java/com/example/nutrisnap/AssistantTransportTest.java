package com.example.nutrisnap;

import com.example.nutrisnap.data.remote.RetryInterceptor;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Proxy lỗi không chứng minh yêu cầu AI chưa chạy; không tự phát sinh lượt AI thứ hai. */
public class AssistantTransportTest {
    private static class Chain implements Interceptor.Chain {
        final Request request;
        final boolean timeout;
        int attempts;
        Chain(String path,boolean post,boolean timeout) {
            Request.Builder b=new Request.Builder().url("https://example.invalid"+path);
            if(post)b.post(RequestBody.create("{}",MediaType.parse("application/json")));
            this.request=b.build();this.timeout=timeout;
        }
        public Request request(){return request;}
        public Response proceed(Request r)throws IOException {
            attempts++;if(timeout)throw new SocketTimeoutException("proxy timeout");
            return new Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(503).message("proxy")
                    .header("Content-Type","text/html").body(ResponseBody.create("busy",MediaType.parse("text/html"))).build();
        }
        public Connection connection(){return null;}
        public Call call(){throw new AssertionError("Không cần call khi không retry yêu cầu AI");}
        public int connectTimeoutMillis(){return 30000;}
        public int readTimeoutMillis(){return 120000;}
        public int writeTimeoutMillis(){return 60000;}
        public Interceptor.Chain withConnectTimeout(int t,TimeUnit unit){return this;}
        public Interceptor.Chain withReadTimeout(int t,TimeUnit unit){return this;}
        public Interceptor.Chain withWriteTimeout(int t,TimeUnit unit){return this;}
    }
    @Test public void proxyFailureNeverResendsGeneratingAiRequests()throws IOException {
        for(String path:new String[]{"/chat","/menu/suggest","/insights/daily","/insights/weekly"}) {
            Chain chain=new Chain(path,!path.startsWith("/insights/"),false);
            try(Response r=new RetryInterceptor().intercept(chain)){assertEquals(503,r.code());}
            assertEquals(1,chain.attempts);
        }
    }
    @Test public void insightTimeoutNeverStartsAnotherAiCall() {
        Chain chain=new Chain("/insights/daily",false,true);
        try {new RetryInterceptor().intercept(chain);fail("Phải trả timeout cho UI");}
        catch(IOException expected){assertTrue(expected instanceof SocketTimeoutException);}
        assertEquals(1,chain.attempts);
    }
}
