package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.MealChanges;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.repository.AssistantRepository;
import com.example.nutrisnap.utils.*;
import java.util.*;

public class MenuViewModel extends ViewModel {
    private final SavedStateHandle saved;
    private final AssistantRepository repo;
    private final MutableLiveData<Resource<MenuPlan>> plan=new MutableLiveData<>();
    private final MutableLiveData<Resource<List<MenuSummary>>> list=new MutableLiveData<>();
    private final MutableLiveData<Event<String>> notice=new MutableLiveData<>();
    public MenuViewModel(SavedStateHandle saved) { this(saved,ServiceLocator.assistant()); }
    public MenuViewModel(SavedStateHandle saved, AssistantRepository repo) { this.saved=saved; this.repo=repo; }
    public LiveData<Resource<MenuPlan>> plan() { return plan; }
    public LiveData<Resource<List<MenuSummary>>> list() { return list; }
    public LiveData<Event<String>> notice() { return notice; }
    public boolean pending() { return saved.get("menu_request_id")!=null; }
    public int days() { Integer d=saved.get("menu_days"); return d==null?1:d; }
    public void setDays(int d) { if (!pending() && !busy()) saved.set("menu_days",d==7?7:1); }
    public boolean busy() { Resource<MenuPlan> r=plan.getValue(); return r!=null && r.isLoading(); }
    public void loadIfNeeded() {
        if (list.getValue()==null) loadList();
        Long id=saved.get("menu_plan_id"); if (plan.getValue()==null && id!=null) open(id);
    }
    public void loadList() {
        if (list.getValue()!=null && list.getValue().isLoading()) return;
        list.setValue(Resource.loading()); repo.menus(list::setValue);
    }
    public void open(long id) {
        if (busy() || pending()) return;
        plan.setValue(Resource.loading()); repo.menu(id,this::finish);
    }
    public void create(boolean consent) {
        if (!consent || busy()) return;
        String id=saved.get("menu_request_id");
        if (id==null) { id=UUID.randomUUID().toString(); saved.set("menu_request_id",id); }
        MenuPlan old=current(); plan.setValue(Resource.loading(old));
        repo.suggest(new MenuIn(days(),id),r -> {
            if (r.data!=null || (r.error!=null && !AssistantDisplay.uncertain(r.error))) saved.remove("menu_request_id");
            finish(r); if (r.data!=null) loadList();
        });
    }
    private MenuPlan current() { Resource<MenuPlan> r=plan.getValue(); return r==null?null:r.data; }
    private void finish(Resource<MenuPlan> r) {
        MenuPlan old=current();
        if (r.data!=null) { saved.set("menu_plan_id",r.data.id); plan.setValue(r); }
        else plan.setValue(Resource.error(r.error,old));
    }
    public void swap(int day,String type,long food) {
        MenuPlan p=current(); if (p==null || p.stale || busy() || pending()) return;
        plan.setValue(Resource.loading(p)); repo.swap(p.id,new SwapIn(day,type,food),this::finish);
    }
    public void add(int day,String type) {
        MenuPlan p=current(); if (p==null || p.stale || busy() || pending()) return;
        plan.setValue(Resource.loading(p));
        repo.add(p.id,new DiaryIn(day,type),r -> {
            if (r.error!=null) notice.setValue(new Event<>(r.error.message));
            else { MealChanges.notifyChanged(); notice.setValue(new Event<>("Đã thêm bữa vào nhật ký.")); }
            // Kể cả timeout: đọc lại đánh dấu added, không tự gửi POST lần hai.
            repo.menu(p.id,this::finish);
        });
    }
}
