package com.example.nutrisnap.ui.admin;

import android.content.Context;
import android.text.*;
import android.view.View;
import android.widget.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.*;
import java.util.function.Consumer;

final class AdminViews {
    private AdminViews() { }
    static TextView text(LinearLayout parent, String value) {
        TextView v = new TextView(parent.getContext());
        v.setText(value); v.setTextSize(16); v.setPadding(8,12,8,12);
        v.setAutoLinkMask(0); v.setLinksClickable(false); v.setSaveEnabled(false);
        parent.addView(v); return v;
    }
    static MaterialButton button(LinearLayout parent, String label, Runnable action) {
        MaterialButton v = new MaterialButton(parent.getContext());
        v.setText(label); v.setOnClickListener(w -> action.run());
        parent.addView(v); return v;
    }
    static TextInputEditText field(LinearLayout parent, String label, String value, Consumer<String> changed) {
        TextInputLayout box = new TextInputLayout(parent.getContext()); box.setHint(label);
        TextInputEditText edit = new TextInputEditText(box.getContext());
        edit.setSaveEnabled(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        edit.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setText(value); box.addView(edit); parent.addView(box);
        edit.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) { }
            public void onTextChanged(CharSequence s,int start,int before,int count) { changed.accept(s.toString()); }
            public void afterTextChanged(Editable e) { }
        });
        return edit;
    }
    static void choices(LinearLayout parent, String label, String[] values, String selected, Consumer<String> changed) {
        text(parent,label);
        Spinner spinner = new Spinner(parent.getContext()); spinner.setSaveEnabled(false);
        spinner.setAdapter(new ArrayAdapter<>(parent.getContext(), android.R.layout.simple_spinner_dropdown_item, values));
        for (int i=0;i<values.length;i++) if (values[i].equals(selected)) spinner.setSelection(i);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v,int i,long id) { changed.accept(values[i]); }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        parent.addView(spinner);
    }
}
