package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.example.nutrisnap.utils.Validators;

import org.junit.Test;

public class ValidatorsTest {

    @Test
    public void email() {
        assertTrue(Validators.isValidEmail("ban@example.com"));
        assertTrue(Validators.isValidEmail("  ban.a+1@sv.tdmu.edu.vn "));
        assertFalse(Validators.isValidEmail("ban@"));
        assertFalse(Validators.isValidEmail("ban example.com"));
        assertFalse(Validators.isValidEmail(null));
    }

    @Test
    public void password_policyMatchesBackend() {
        assertNull(Validators.passwordError("MatKhau@123"));
        assertTrue(Validators.passwordError("matkhau@123").contains("chữ hoa"));
        assertTrue(Validators.passwordError("MATKHAU@123").contains("chữ thường"));
        assertTrue(Validators.passwordError("MatKhau@abc").contains("chữ số"));
        assertTrue(Validators.passwordError("MatKhau123").contains("ký tự đặc biệt"));
        assertTrue(Validators.passwordError("Mk@1").contains("tối thiểu 8"));
    }

    @Test
    public void parseNumber_acceptsVietnameseComma() {
        assertEquals(65.5, Validators.parseNumber("65,5"), 1e-9);
        assertEquals(170.0, Validators.parseNumber(" 170 "), 1e-9);
        assertNull(Validators.parseNumber(""));
        assertNull(Validators.parseNumber("abc"));
    }
}
