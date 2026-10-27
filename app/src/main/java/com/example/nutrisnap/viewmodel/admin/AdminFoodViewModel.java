package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.*;
import com.google.gson.*;
import java.util.*;
import retrofit2.Call;

public class AdminFoodViewModel extends ViewModel {
    private final AdminRepository repository=ServiceLocator.admin();
    public long id;
    public boolean loaded, writing;
    public Map<String,String> draft=AdminFoodForm.defaults();
    public final MutableLiveData<Resource<JsonObject>> food=new MutableLiveData<>();
    public final MutableLiveData<Event<Resource<JsonObject>>> result=new MutableLiveData<>();
    private final Runnable cleaner=() -> { draft.clear(); food.postValue(null); result.postValue(null); loaded=false; };
    public AdminFoodViewModel() { AdminMemory.register(cleaner); }
    public void load() {
        if(id==0) { loaded=true; food.setValue(Resource.success(new JsonObject())); return; }
        food.setValue(Resource.loading());
        repository.execute(repository.api.food(id),r -> {
            if(r.data!=null) {
                draft=AdminFoodForm.defaults();
                for(String k:AdminFoodForm.FIELDS) if(r.data.has(k) && !r.data.get(k).isJsonNull()) {
                    if(k.equals("ingredient_tags")) {
                        List<String> tags=new ArrayList<>(); for(JsonElement t:r.data.getAsJsonArray(k)) tags.add(t.getAsString()); draft.put(k,String.join("|",tags));
                    } else draft.put(k,r.data.get(k).getAsString());
                }
                loaded=true;
            }
            food.setValue(r);
        });
    }
    public AdminApi api() { return repository.api; }
    public void save(JsonObject b) { write(id==0 ? api().create(b) : api().update(id,b),true); }
    public void write(Call<JsonObject> call,boolean saving) {
        if(writing) return; writing=true;
        repository.execute(call,r -> {
            writing=false;
            if(r.data!=null && saving && r.data.has("food")) id=r.data.getAsJsonObject("food").get("id").getAsLong();
            result.setValue(new Event<>(r));
            if(r.status==Resource.Status.SUCCESS) load();
        });
    }
    @Override protected void onCleared() { AdminMemory.remove(cleaner); draft.clear(); }
}
