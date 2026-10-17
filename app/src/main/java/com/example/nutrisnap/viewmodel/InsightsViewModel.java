package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AssistantModels.Insight;
import com.example.nutrisnap.data.repository.AssistantRepository;
import com.example.nutrisnap.utils.Resource;

public class InsightsViewModel extends ViewModel {
    private final AssistantRepository repo;
    private final MutableLiveData<Resource<Insight>> day=new MutableLiveData<>(), week=new MutableLiveData<>();
    private int generation;
    public InsightsViewModel() { this(ServiceLocator.assistant()); }
    public InsightsViewModel(AssistantRepository repo) { this.repo=repo; }
    public LiveData<Resource<Insight>> state(boolean weekly) { return weekly?week:day; }
    public void loadIfNeeded(boolean weekly,boolean consent) { if (state(weekly).getValue()==null) load(weekly,false,consent); }
    public void load(boolean weekly,boolean refresh,boolean consent) {
        if (!consent) return;
        MutableLiveData<Resource<Insight>> state=weekly?week:day;
        Resource<Insight> r=state.getValue(); if (r!=null && r.isLoading()) return;
        Insight old=r==null?null:r.data;
        if (refresh && (old==null || !old.can_refresh)) return;
        state.setValue(Resource.loading(old));
        int gen=generation;
        com.example.nutrisnap.data.remote.ApiCall.Listener<Insight> cb=result -> {
            if(gen==generation)state.setValue(result.error==null?result:Resource.error(result.error,old));
        };
        if(old!=null&&!refresh)repo.checkInsight(weekly,cb);else repo.insight(weekly,refresh,cb);
    }
    public void invalidate() { generation++;day.setValue(null);week.setValue(null); }
}
