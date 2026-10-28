package com.example.nutrisnap.data.remote.admin;

import com.google.gson.*;
import java.util.*;

/** Ràng buộc phản hồi nhanh; backend vẫn kiểm tra lại FoodWrite. */
public final class AdminFoodForm {
    private AdminFoodForm() { }
    public static final String[] FIELDS = {"code","name_vi","name_en","category","food_kind","kcal_100g",
            "protein_100g","carb_100g","fat_100g","fiber_100g","sodium_mg_100g","default_serving_g",
            "serving_label","source","source_ref","needs_verification","ingredient_tags"};
    /** Khóa lỗi chung cho tổng protein + carb + fat (không thuộc riêng trường nào). */
    public static final String MACROS = "macros";
    public static final String[] TAGS = {"meat","poultry","fish","shellfish","egg","milk","peanut","tree_nut","soy","gluten","sesame"};
    public static Map<String,String> defaults() {
        Map<String,String> m=new LinkedHashMap<>(); for(String k:FIELDS) m.put(k,"");
        m.put("food_kind","dish"); m.put("source","custom"); m.put("default_serving_g","100"); m.put("needs_verification","false"); return m;
    }
    /** Ném lỗi đầu tiên (thứ tự kiểm tra như trước) nếu form chưa hợp lệ. */
    public static JsonObject body(Map<String,String> m) {
        Map<String,String> errors=new LinkedHashMap<>();
        JsonObject b=build(m,errors);
        if(!errors.isEmpty()) throw new IllegalArgumentException(errors.values().iterator().next());
        return b;
    }
    /** Mọi lỗi theo trường (khóa trong FIELDS hoặc MACROS) để giao diện hiện ngay cạnh ô nhập. */
    public static Map<String,String> errors(Map<String,String> m) {
        Map<String,String> errors=new LinkedHashMap<>(); build(m,errors); return errors;
    }
    private static JsonObject build(Map<String,String> m,Map<String,String> errors) {
        JsonObject b=new JsonObject();
        for(String k:new String[]{"code","name_vi","category","source_ref"}) {
            String v=value(m,k); int max=k.equals("source_ref") ? 1000 : 120;
            if(v.isEmpty() || v.length()>max) errors.put(k,k+": bắt buộc, tối đa "+max+" ký tự");
            else b.addProperty(k,v);
        }
        if(!errors.containsKey("code") && !value(m,"code").matches("[a-z0-9]+(-[a-z0-9]+)*"))
            errors.put("code","Code chỉ dùng chữ thường không dấu, số và dấu -");
        choice(b,m,errors,"source","VN_FCT","USDA","custom","recipe"); choice(b,m,errors,"food_kind","dish","ingredient","drink","snack");
        for(String k:new String[]{"name_en","serving_label"}) {
            String v=value(m,k); if(v.length()>120) { errors.put(k,k+": tối đa 120 ký tự"); continue; }
            if(!v.isEmpty()) b.addProperty(k,v);
        }
        numeric(b,m,errors,"kcal_100g",920,false); numeric(b,m,errors,"protein_100g",100,false);
        numeric(b,m,errors,"carb_100g",100,false); numeric(b,m,errors,"fat_100g",100,false);
        numeric(b,m,errors,"fiber_100g",100,true); numeric(b,m,errors,"sodium_mg_100g",100000,true);
        numeric(b,m,errors,"default_serving_g",5000,false);
        if(b.has("default_serving_g") && b.get("default_serving_g").getAsDouble()<=0) errors.put("default_serving_g","Khẩu phần phải lớn hơn 0");
        if(b.has("protein_100g") && b.has("carb_100g") && b.has("fat_100g")
                && b.get("protein_100g").getAsDouble()+b.get("carb_100g").getAsDouble()+b.get("fat_100g").getAsDouble()>100.5)
            errors.put(MACROS,"Tổng protein + carb + fat tối đa 100,5 g/100 g");
        if(choice(b,m,errors,"needs_verification","true","false")) b.addProperty("needs_verification",Boolean.parseBoolean(value(m,"needs_verification")));
        Set<String> allowed=new HashSet<>(Arrays.asList(TAGS));
        JsonArray tags=new JsonArray(); Set<String> unique=new LinkedHashSet<>();
        if(!value(m,"ingredient_tags").isEmpty()) for(String t:value(m,"ingredient_tags").split("\\|")) {
            if(!allowed.contains(t.trim())) { errors.putIfAbsent("ingredient_tags","Tag nguyên liệu không hợp lệ: "+t.trim()); continue; }
            unique.add(t.trim());
        }
        for(String tag:unique) tags.add(tag); b.add("ingredient_tags",tags); return b;
    }
    private static String value(Map<String,String> m,String k) { String v=m.get(k); return v==null ? "" : v.trim(); }
    private static boolean choice(JsonObject b,Map<String,String> m,Map<String,String> errors,String k,String... allowed) {
        String v=value(m,k); if(!Arrays.asList(allowed).contains(v)) { errors.put(k,k+": giá trị không hợp lệ"); return false; }
        b.addProperty(k,v); return true;
    }
    private static void numeric(JsonObject b,Map<String,String> m,Map<String,String> errors,String k,double max,boolean optional) {
        String s=value(m,k); if(optional && s.isEmpty()) return;
        try { double v=Double.parseDouble(s); if(!Double.isFinite(v) || v<0 || v>max) throw new NumberFormatException(); b.addProperty(k,v); }
        catch(NumberFormatException e) { errors.put(k,k+": nhập số từ 0 đến "+(max==Math.floor(max) ? String.valueOf((long)max) : String.valueOf(max))); }
    }
}
