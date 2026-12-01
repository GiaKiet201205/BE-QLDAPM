package com.example.demo.service;

public final class CourseProgram {

    private CourseProgram() {}

    public static String canonicalCourseId(String courseId) {
        if (courseId == null) {
            return null;
        }

        return switch (courseId) {
            case "toeic-650" -> "course-toeic";
            case "ielts-starter" -> "course-ielts";
            default -> courseId;
        };
    }

    public static boolean sameProgram(
            String firstCourseId,
            String secondCourseId
    ) {
        if (firstCourseId == null || secondCourseId == null) {
            return false;
        }

        return canonicalCourseId(firstCourseId)
                .equals(canonicalCourseId(secondCourseId));
    }
}