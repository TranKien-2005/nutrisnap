package com.example.nutrisnap.data.remote.admin;

import com.google.gson.*;
import java.util.*;

/** Ràng buộc phản hồi nhanh; backend vẫn kiểm tra lại FoodWrite. */
public final class AdminFoodForm {
    private AdminFoodForm() { }
    public static final String[] FIELDS = {"code","name_vi","name_en","category","food_kind","kcal_100g",
            "protein_100g","carb_100g","fat_100g","fiber_100g","sodium_mg_100g","default_serving_g",
            "serving_label","source","source_ref","needs_verification","ingredient_tags"};
    public static Map<String,String> defaults() {
        Map<String,String> m=new LinkedHashMap<>(); for(String k:FIELDS) m.put(k,"");
        m.put("food_kind","dish"); m.put("source","custom"); m.put("default_serving_g","100"); m.put("needs_verification","false"); return m;
    }
    public static JsonObject body(Map<String,String> m) {
        JsonObject b=new JsonObject();
        for(String k:new String[]{"code","name_vi","category","source_ref"}) {
            String v=m.get(k).trim(); int max=k.equals("source_ref") ? 1000 : 120;
            if(v.isEmpty() || v.length()>max) throw new IllegalArgumentException(k+": bắt buộc, tối đa "+max+" ký tự");
            b.addProperty(k,v);
        }
        if(!m.get("code").trim().matches("[a-z0-9]+(-[a-z0-9]+)*")) throw new IllegalArgumentException("Code chỉ dùng chữ thường không dấu, số và dấu -");
        choice(b,m,"source","VN_FCT","USDA","custom","recipe"); choice(b,m,"food_kind","dish","ingredient","drink","snack");
        for(String k:new String[]{"name_en","serving_label"}) {
            String v=m.get(k).trim(); if(v.length()>120) throw new IllegalArgumentException(k+": tối đa 120 ký tự");
            if(!v.isEmpty()) b.addProperty(k,v);
        }
        numeric(b,m,"kcal_100g",920,false); numeric(b,m,"protein_100g",100,false);
        numeric(b,m,"carb_100g",100,false); numeric(b,m,"fat_100g",100,false);
        numeric(b,m,"fiber_100g",100,true); numeric(b,m,"sodium_mg_100g",100000,true);
        numeric(b,m,"default_serving_g",5000,false);
        if(b.get("default_serving_g").getAsDouble()<=0) throw new IllegalArgumentException("Khẩu phần phải lớn hơn 0");
        if(b.get("protein_100g").getAsDouble()+b.get("carb_100g").getAsDouble()+b.get("fat_100g").getAsDouble()>100.5)
            throw new IllegalArgumentException("Tổng protein + carb + fat tối đa 100,5 g/100 g");
        choice(b,m,"needs_verification","true","false"); b.addProperty("needs_verification",Boolean.parseBoolean(m.get("needs_verification")));
        Set<String> allowed=new HashSet<>(Arrays.asList("meat","poultry","fish","shellfish","egg","milk","peanut","tree_nut","soy","gluten","sesame"));
        JsonArray tags=new JsonArray(); Set<String> unique=new LinkedHashSet<>();
        if(!m.get("ingredient_tags").trim().isEmpty()) for(String t:m.get("ingredient_tags").split("\\|")) {
            if(!allowed.contains(t.trim())) throw new IllegalArgumentException("Tag nguyên liệu không hợp lệ: "+t.trim()); unique.add(t.trim());
        }
        for(String tag:unique) tags.add(tag); b.add("ingredient_tags",tags); return b;
    }
    private static void choice(JsonObject b,Map<String,String> m,String k,String... allowed) {
        String v=m.get(k).trim(); if(!Arrays.asList(allowed).contains(v)) throw new IllegalArgumentException(k+": giá trị không hợp lệ"); b.addProperty(k,v);
    }
    private static void numeric(JsonObject b,Map<String,String> m,String k,double max,boolean optional) {
        String s=m.get(k).trim(); if(optional && s.isEmpty()) return;
        try { double v=Double.parseDouble(s); if(!Double.isFinite(v) || v<0 || v>max) throw new NumberFormatException(); b.addProperty(k,v); }
        catch(NumberFormatException e) { throw new IllegalArgumentException(k+": nhập số từ 0 đến "+max); }
    }
}
