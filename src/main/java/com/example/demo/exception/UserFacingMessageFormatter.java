package com.example.demo.exception;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Formats display copy only; never modifies business codes, persisted values or warning consent keys. */
public final class UserFacingMessageFormatter {
    private UserFacingMessageFormatter() {}

    private static final Map<String, String> TARGET_LABELS = Map.of(
        "LR_TOTAL", "Nghe & Đọc (TOEIC)",
        "SW_TOTAL", "Nói & Viết (TOEIC)",
        "OVERALL_BAND", "Điểm Overall (IELTS)",
        "OVERALL_1_6", "Điểm Overall (TOEFL)",
        "TOTAL", "Tổng điểm"
    );
    private static final Pattern RAW_MAP = Pattern.compile(
        "\\{([A-Z][A-Z0-9_]*=-?\\d+(?:\\.\\d+)?(?:,\\s*[A-Z][A-Z0-9_]*=-?\\d+(?:\\.\\d+)?)*)\\}"
    );

    public static String label(String type) {
        if (type == null || type.isBlank()) return "Mục tiêu học tập";
        String known = TARGET_LABELS.get(type);
        if (known != null) return known;
        return type.replace('_', ' ').trim().toLowerCase(Locale.ROOT);
    }

    public static String targets(Map<String, BigDecimal> targets) {
        if (targets == null || targets.isEmpty()) return "chưa thiết lập";
        return targets.entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(entry -> label(entry.getKey()) + ": " + entry.getValue().stripTrailingZeros().toPlainString())
            .collect(java.util.stream.Collectors.joining("; "));
    }

    public static String display(String message) {
        if (message == null || message.isBlank()) return "Không thể xử lý yêu cầu. Vui lòng thử lại.";
        // Legacy Java Map.toString() must not reach the UI as {LR_TOTAL=...}.
        Matcher maps = RAW_MAP.matcher(message);
        StringBuffer buffer = new StringBuffer();
        while (maps.find()) {
            Map<String, BigDecimal> parsed = new LinkedHashMap<>();
            for (String field : maps.group(1).split(",\\s*")) {
                String[] entry = field.split("=", 2);
                parsed.put(entry[0], new BigDecimal(entry[1]));
            }
            maps.appendReplacement(buffer, Matcher.quoteReplacement(targets(parsed)));
        }
        maps.appendTail(buffer);
        String formatted = buffer.toString();
        for (Map.Entry<String, String> entry : TARGET_LABELS.entrySet()) {
            formatted = formatted.replaceAll(
                "(?<![A-Za-z0-9_])" + Pattern.quote(entry.getKey()) + "(?![A-Za-z0-9_])",
                Matcher.quoteReplacement(entry.getValue())
            );
        }
        return formatted;
    }

    public static String field(String rawField) {
        if (rawField == null) return "Dữ liệu";
        if (rawField.contains("requiredTarget") || rawField.contains("targetRequirements")) return "Mục tiêu lớp học";
        if (rawField.contains("targetType")) return "Loại mục tiêu";
        if (rawField.contains("studentIds")) return "Danh sách học viên";
        if (rawField.contains("courseId")) return "Khóa học";
        if (rawField.contains("classCode")) return "Mã lớp";
        if (rawField.contains("startDate")) return "Ngày khai giảng";
        if (rawField.contains("endDate")) return "Ngày kết thúc";
        if (rawField.contains("paymentDueDate")) return "Hạn đóng học phí";
        if (rawField.contains("fullName")) return "Họ và tên";
        if (rawField.contains("email")) return "Email";
        if (rawField.contains("phone")) return "Số điện thoại";
        return "Thông tin nhập";
    }
}
