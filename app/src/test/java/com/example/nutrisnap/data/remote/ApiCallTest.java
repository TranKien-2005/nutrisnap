package com.example.nutrisnap.data.remote;

import com.example.nutrisnap.utils.Resource;

import org.junit.Test;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.EventListener;
import okhttp3.OkHttpClient;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Retrofit;
import retrofit2.http.GET;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ApiCallTest {
    interface Endpoint {
        @GET("/")
        Call<ResponseBody> request();
    }

    @Test
    public void callTimeoutReachesListenerEvenWhenOkHttpCancelsCall() throws InterruptedException {
        CountDownLatch canceled = new CountDownLatch(1);
        OkHttpClient client = new OkHttpClient.Builder()
                .callTimeout(100, TimeUnit.MILLISECONDS)
                .eventListener(new EventListener() {
                    @Override public void canceled(okhttp3.Call call) {
                        canceled.countDown();
                    }
                })
                .addInterceptor(chain -> {
                    try {
                        canceled.await(2, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException(e);
                    }
                    throw new IOException("Connection closed");
                })
                .build();
        Call<ResponseBody> call = new Retrofit.Builder()
                .baseUrl("http://localhost/")
                .client(client)
                .build()
                .create(Endpoint.class)
                .request();
        CountDownLatch delivered = new CountDownLatch(1);
        AtomicReference<Resource<ResponseBody>> result = new AtomicReference<>();

        ApiCall.enqueue(call, response -> {
            result.set(response);
            delivered.countDown();
        });

        assertTrue("A timed-out request must leave the loading state", delivered.await(3, TimeUnit.SECONDS));
        assertTrue(call.isCanceled());
        assertEquals(Resource.Status.ERROR, result.get().status);
        assertEquals(ApiError.Kind.TIMEOUT, result.get().error.kind);
    }
}
