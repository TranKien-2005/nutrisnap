package com.example.nutrisnap.viewmodel.admin;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.remote.admin.*;
import com.example.nutrisnap.utils.Resource;

public class AdminGateViewModel extends ViewModel {
    private final AdminRepository repository;
    private final MutableLiveData<Resource<AdminModels.Access>> access = new MutableLiveData<>();
    private int request;
    private final Runnable cleaner = () -> { request++; repositoryCancel(); access.postValue(null); };
    public AdminGateViewModel() { this(ServiceLocator.admin()); }
    public AdminGateViewModel(AdminRepository repository) {
        this.repository = repository;
        AdminMemory.register(cleaner);
    }
    private void repositoryCancel() { repository.cancel(); }
    public LiveData<Resource<AdminModels.Access>> access() { return access; }
    public void refresh() {
        int id = ++request;
        access.setValue(Resource.loading());
        repository.me(r -> { if (id == request) access.setValue(r); });
    }
    @Override protected void onCleared() { request++; AdminMemory.remove(cleaner); }
}
