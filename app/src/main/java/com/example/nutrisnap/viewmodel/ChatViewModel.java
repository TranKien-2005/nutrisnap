package com.example.nutrisnap.viewmodel;

import androidx.lifecycle.*;
import com.example.nutrisnap.ServiceLocator;
import com.example.nutrisnap.data.model.AssistantModels.*;
import com.example.nutrisnap.data.repository.AssistantRepository;
import com.example.nutrisnap.data.remote.ApiError;
import com.example.nutrisnap.utils.*;
import java.util.*;

/** Không chèn tin giả: chỉ chèn hai tin đã lưu từ backend sau khi gửi thành công. */
public class ChatViewModel extends ViewModel {
    private final SavedStateHandle saved;
    private final AssistantRepository repo;
    private final MutableLiveData<List<Message>> messages=new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<Boolean> busy=new MutableLiveData<>(false), loading=new MutableLiveData<>(false);
    private final MutableLiveData<History> history=new MutableLiveData<>();
    private final MutableLiveData<ApiError> error=new MutableLiveData<>();
    private final MutableLiveData<Event<String>> notice=new MutableLiveData<>();
    private boolean loaded, clearing;
    private int generation;
    public ChatViewModel(SavedStateHandle saved) { this(saved, ServiceLocator.assistant()); }
    public ChatViewModel(SavedStateHandle saved, AssistantRepository repo) {
        this.saved=saved; this.repo=repo;
        if (!saved.contains("chat_draft")) saved.set("chat_draft", "");
    }
    public android.os.Parcelable scroll() { return saved.get("chat_scroll"); }
    public void saveScroll(android.os.Parcelable state) { saved.set("chat_scroll",state); }
    public LiveData<List<Message>> messages() { return messages; }
    public LiveData<Boolean> busy() { return busy; }
    public LiveData<Boolean> loading() { return loading; }
    public LiveData<History> history() { return history; }
    public LiveData<ApiError> error() { return error; }
    public LiveData<Event<String>> notice() { return notice; }
    public LiveData<String> draftLive() { return saved.getLiveData("chat_draft", ""); }
    public String draft() { String s=saved.get("chat_draft"); return s==null?"":s; }
    public boolean pending() { return saved.get("chat_id")!=null; }
    public void setDraft(String s) { if (!Boolean.TRUE.equals(busy.getValue()) && !pending()) saved.set("chat_draft", s); }
    public void loadIfNeeded() { if (!loaded && !Boolean.TRUE.equals(loading.getValue())) load(false); }
    public void load(boolean older) {
        if (Boolean.TRUE.equals(loading.getValue()) || clearing) return;
        History h=history.getValue();
        if (older && (h==null || !h.has_more)) return;
        int gen=generation;
        loading.setValue(true); error.setValue(null);
        repo.history(older?h.next_before_id:null, r -> {
            if (gen!=generation) return;
            loading.setValue(false);
            if (r.data!=null) {
                loaded=true; history.setValue(r.data);
                merge(r.data.messages);
            } else error.setValue(r.error);
        });
    }
    private void merge(List<Message> incoming) {
        TreeMap<Long,Message> map=new TreeMap<>();
        for (Message m:messages.getValue()) map.put(m.id,m);
        for (Message m:incoming) map.put(m.id,m);
        messages.setValue(new ArrayList<>(map.values()));
    }
    public boolean send(boolean consent) {
        History h=history.getValue(); String text=draft().trim();
        if (!consent || clearing || Boolean.TRUE.equals(busy.getValue()) || h==null || (!h.enabled && !pending()) || text.isEmpty()) return false;
        if (!pending() && text.codePointCount(0,text.length())>h.max_chars) {
            error.setValue(new ApiError(ApiError.Kind.HTTP,422,"MESSAGE_TOO_LONG","Tin nhắn vượt giới hạn ký tự của backend.")); return false;
        }
        String id=saved.get("chat_id");
        if (id==null) { id=UUID.randomUUID().toString(); saved.set("chat_id",id); }
        busy.setValue(true); error.setValue(null);
        repo.send(new ChatIn(text,id), r -> {
            if (r.data!=null) {
                merge(Arrays.asList(r.data.user_message,r.data.reply));
                h.remaining=r.data.remaining; h.limit=r.data.limit; history.setValue(h);
                saved.remove("chat_id"); saved.set("chat_draft", "");
            } else {
                if (r.error!=null && !AssistantDisplay.uncertain(r.error)) saved.remove("chat_id");
                error.setValue(r.error);
            }
            // Mở khóa sau khi đã cập nhật mã đang chờ, để nút xóa không đọc trạng thái cũ.
            busy.setValue(false);
        });
        return true;
    }
    public void clear() {
        if (clearing || pending() || Boolean.TRUE.equals(busy.getValue())) return;
        clearing=true; busy.setValue(true);
        repo.clear(r -> {
            clearing=false; busy.setValue(false);
            if (r.error!=null) error.setValue(r.error);
            else { generation++; loading.setValue(false); loaded=false;
                messages.setValue(new ArrayList<>()); history.setValue(null); loadIfNeeded();
                notice.setValue(new Event<>("Đã xóa lịch sử chat.")); }
        });
    }
    public void report(Message m) {
        if (!AssistantDisplay.reportable(m) || Boolean.TRUE.equals(busy.getValue())) return;
        busy.setValue(true);
        repo.report(m.id,r -> {
            busy.setValue(false);
            if (r.data!=null) { merge(Collections.singletonList(r.data)); notice.setValue(new Event<>("Đã gửi báo cáo.")); }
            else error.setValue(r.error);
        });
    }
}
