BEGIN;

-- Kiểm tra dữ liệu trước khi chuyển đổi.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM student_targets
        WHERE
            (
                course_id = 'toeic-650'
                AND target_type NOT IN ('LR_TOTAL', 'SW_TOTAL')
            )
            OR
            (
                course_id = 'ielts-starter'
                AND target_type <> 'OVERALL_BAND'
            )
    ) THEN
        RAISE EXCEPTION
            'Legacy courses contain unsupported target types';
    END IF;
END $$;

-- Gộp Target về chương trình chứng chỉ chuẩn.
-- Nếu đã tồn tại Target, giữ giá trị cao nhất.

INSERT INTO student_targets (
    student_target_id,
    student_id,
    course_id,
    target_type,
    target_value
)
SELECT
    'target-' || md5(
        student_id || ':' ||
        canonical_course_id || ':' ||
        target_type
    ),
    student_id,
    canonical_course_id,
    target_type,
    MAX(target_value)
FROM (
    SELECT
        student_id,
        CASE course_id
            WHEN 'toeic-650' THEN 'course-toeic'
            WHEN 'ielts-starter' THEN 'course-ielts'
        END AS canonical_course_id,
        target_type,
        target_value
    FROM student_targets
    WHERE course_id IN (
        'toeic-650',
        'ielts-starter'
    )
) AS legacy_targets

GROUP BY
    student_id,
    canonical_course_id,
    target_type

ON CONFLICT (
    student_id,
    course_id,
    target_type
)
DO UPDATE SET
    target_value = GREATEST(
        student_targets.target_value,
        EXCLUDED.target_value
    );

-- Chỉ xóa Target cũ sau khi đã gộp thành công.
DELETE FROM student_targets
WHERE course_id IN (
    'toeic-650',
    'ielts-starter'
);

COMMIT;