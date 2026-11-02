package com.example.nutrisnap;

import static org.junit.Assert.assertEquals;

import com.example.nutrisnap.utils.ChatText;

import org.junit.Test;

public class ChatTextTest {

    @Test
    public void bulletsBecomeDots() {
        assertEquals("• Trứng\n• Đậu phụ", ChatText.bullets("* Trứng\n- Đậu phụ"));
    }

    @Test
    public void mathAndHtmlStayLiteral() {
        assertEquals("2 * 3 = 6 <b>x</b>", ChatText.bullets("2 * 3 = 6 <b>x</b>"));
    }
}
