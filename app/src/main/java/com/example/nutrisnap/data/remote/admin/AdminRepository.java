package com.example.nutrisnap.data.remote.admin;

import com.example.nutrisnap.data.remote.*;
import com.example.nutrisnap.utils.Resource;
import java.util.*;
import retrofit2.Call;

public class AdminRepository {
    public final AdminApi api;
    private final Set<Call<?>> calls = Collections.synchronizedSet(new HashSet<>());
    public AdminRepository(AdminApi api) { this.api = api; }
    public void me(ApiCall.Listener<AdminModels.Access> listener) { execute(api.me(), listener); }
    public <T> void execute(Call<T> call, ApiCall.Listener<T> listener) {
        long generation = AdminMemory.epoch();
        calls.add(call);
        ApiCall.enqueue(call, result -> {
            calls.remove(call);
            if (generation == AdminMemory.epoch()) listener.onResult(result);
        });
    }
    public void cancel() {
        synchronized (calls) { for (Call<?> c : calls) c.cancel(); calls.clear(); }
    }
}
