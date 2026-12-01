package com.example.demo.exception;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class UserFacingMessageFormatterTest {
    @Test void legacyTargetMapIsReadable() {
        String actual = UserFacingMessageFormatter.display(
            "Bạn đang học lớp TOEIC (Target: {LR_TOTAL=750.00, SW_TOTAL=240.00}).");
        assertFalse(actual.contains("LR_TOTAL"));
        assertFalse(actual.contains("SW_TOTAL"));
        assertFalse(actual.contains("{"));
        assertTrue(actual.contains("Nghe & Đọc (TOEIC): 750"));
        assertTrue(actual.contains("Nói & Viết (TOEIC): 240"));
    }
    @Test void unknownTargetsRemainUnderstandable() {
        assertEquals("diem bai thi: 8",
            UserFacingMessageFormatter.targets(Map.of("DIEM_BAI_THI", BigDecimal.valueOf(8))));
    }
    @Test void validationFieldDoesNotExposeJavaPropertyPath() {
        assertEquals("Mục tiêu lớp học",
            UserFacingMessageFormatter.field("targetRequirements[0].requiredTarget"));
    }
    @Test void normalVietnameseMessageRemainsIntact() {
        assertEquals("Lớp đã đóng đăng ký.",
            UserFacingMessageFormatter.display("Lớp đã đóng đăng ký."));
    }
}
