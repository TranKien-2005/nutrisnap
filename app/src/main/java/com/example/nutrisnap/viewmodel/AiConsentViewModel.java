package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AssistantModels.Consent;
import com.example.nutrisnap.data.repository.AssistantRepository;
import com.example.nutrisnap.utils.Resource;

/** Quyết định đồng ý chỉ đến từ server, không ghi checkbox cục bộ. */
public class AiConsentViewModel extends ViewModel {
    private final AssistantRepository repo;
    private final MutableLiveData<Resource<Consent>> state = new MutableLiveData<>();
    public AiConsentViewModel() { this(ServiceLocator.assistant()); }
    public AiConsentViewModel(AssistantRepository repo) { this.repo=repo; }
    public LiveData<Resource<Consent>> state() { return state; }
    public boolean accepted() { Resource<Consent> r=state.getValue(); return r!=null && r.data!=null && r.data.accepted && !r.isLoading(); }
    public void loadIfNeeded() { if (state.getValue()==null) load(); }
    public void load() {
        if (busy()) return;
        state.setValue(Resource.loading()); repo.consent(state::setValue);
    }
    public boolean busy() { return state.getValue()!=null && state.getValue().isLoading(); }
    public void accept() {
        Resource<Consent> r=state.getValue();
        if(r!=null&&r.data!=null)accept(r.data.required_version);
    }
    public void accept(String displayedVersion) {
        Resource<Consent> r=state.getValue(); if (busy() || r==null || r.data==null) return;
        // Không đồng ý một phiên bản khác với văn bản vừa hiển thị trong hộp thoại.
        if(!java.util.Objects.equals(displayedVersion,r.data.required_version)){load();return;}
        state.setValue(Resource.loading(r.data));
        repo.accept(displayedVersion,result->{
            state.setValue(result);
            if(result.error!=null&&result.error.is("AI_POLICY_CHANGED"))load();
        });
    }
    public void revoke() {
        if (busy()) return;
        state.setValue(Resource.loading()); repo.revoke(state::setValue);
    }
}
