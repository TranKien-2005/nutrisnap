package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.data.model.MealItemDraft;
import com.example.nutrisnap.data.model.MealModels.FoodItem;
import com.example.nutrisnap.data.model.MealModels.MealItemIn;
import com.example.nutrisnap.data.model.MealModels.MealItemOut;

import org.junit.Test;

/** Sửa bữa đã lưu (U10): giữ số đã ghi khi chưa đổi gì, tính lại theo số liệu hiện tại khi đổi gam / món. */
public class MealEditDraftTest {

    private static final double EPS = 1e-9;

    /** Phở đã ghi 400 g = 312 kcal (lúc đó 78 kcal / 100 g); hiện admin đã sửa thành 80 kcal / 100 g. */
    private static MealItemOut loggedPho() {
        MealItemOut o = new MealItemOut();
        o.id = 31;
        o.foodId = 15L;
        o.nameSnapshot = "Phở bò";
        o.aiLabel = "Phở bò";
        o.grams = 400;
        o.kcal = 312;
        o.protein = 20;
        o.carb = 36;
        o.fat = 8;
        o.kcal100g = 80.0;
        o.protein100g = 5.0;
        o.carb100g = 9.0;
        o.fat100g = 2.0;
        return o;
    }

    @Test
    public void unchangedItem_showsLoggedNumbers_andSendsOnlyIdFoodGrams() {
        MealItemDraft d = MealItemDraft.fromMealItem(loggedPho());
        assertTrue(d.isUnchangedLogged());
        assertEquals(312.0, d.nutrition().kcal, EPS);          // không phải 320 theo số liệu mới
        MealItemIn in = d.toRequest();
        assertEquals(Long.valueOf(31), in.id);
        assertEquals(Long.valueOf(15), in.foodId);
        assertNull(in.manualKcal);                              // backend giữ nguyên số đã ghi
    }

    @Test
    public void changedGrams_previewUsesCurrentPer100g() {
        MealItemDraft d = MealItemDraft.fromMealItem(loggedPho());
        d.grams = 500;
        assertFalse(d.isUnchangedLogged());
        assertEquals(400.0, d.nutrition().kcal, EPS);          // 80 / 100 × 500
        d.grams = 400;                                          // đổi lại như cũ -> lại là số đã ghi
        assertEquals(312.0, d.nutrition().kcal, EPS);
    }

    @Test
    public void swappedFood_dropsLoggedNumbers() {
        MealItemDraft d = MealItemDraft.fromMealItem(loggedPho());
        FoodItem bun = new FoodItem();
        bun.id = 7;
        bun.nameVi = "Bún bò Huế";
        bun.kcal100g = 90.0;
        d.applyFood(bun);
        assertEquals(360.0, d.nutrition().kcal, EPS);
        assertEquals("Phở bò", d.toRequest().aiLabel);
    }

    @Test
    public void manualItem_keepsManualNumbers_andAlwaysSendsThemWithoutFoodId() {
        MealItemOut o = new MealItemOut();
        o.id = 32;
        o.nameSnapshot = "Bánh nhà làm";
        o.grams = 60;
        o.kcal = 250;
        o.isManual = true;
        MealItemDraft d = MealItemDraft.fromMealItem(o);
        assertEquals(250.0, d.nutrition().kcal, EPS);
        MealItemIn in = d.toRequest();
        assertEquals("Bánh nhà làm", in.name);                  // backend bắt buộc name + manual_kcal
        assertEquals(250.0, in.manualKcal, EPS);
    }

    @Test
    public void deletedFoodChangedGrams_needsManualData() {
        MealItemOut o = loggedPho();
        o.kcal100g = null;                                      // món gốc đã bị xóa
        MealItemDraft d = MealItemDraft.fromMealItem(o);
        assertFalse(d.needsData());                             // chưa đổi: dùng số đã ghi
        d.grams = 300;
        assertTrue(d.needsData());                              // đổi gam: không có số liệu để tính -> nhập tay
        assertFalse(d.isResolved());
    }
}
