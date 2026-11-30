package com.example.demo.storefront;

import com.example.demo.service.CourseProgram;
import com.example.demo.storefront.StoreDtos.ProgramWarning;
import com.example.demo.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Shared preflight and fulfillment checks; caller holds the user and class locks. */
public final class StoreEnrollmentGuard {
    private StoreEnrollmentGuard() {}
    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }
    // Use one reservation predicate everywhere, including manual roster changes.
    // Deferred applications require Admin review and do not reserve a seat indefinitely.
    public static final String RESERVED = "o.status='PENDING' AND NOT o.payment_deferred AND (o.payment_status='PAID' OR o.reservation_expires_at>CURRENT_TIMESTAMP OR EXISTS(SELECT 1 FROM payment_attempts a WHERE a.order_id=o.order_id AND a.status IN ('CREATING','PENDING') AND a.expires_at>CURRENT_TIMESTAMP))";
    public static final String ENROLLMENT_ERROR = "Đã thanh toán. Trung tâm cần kiểm tra điều kiện ghi danh và sẽ liên hệ bạn.";
    public static void requireAccount(JdbcTemplate db, String username) {
        if (db.queryForObject("SELECT count(*) FROM users WHERE username=? AND role_id='USER' AND status='ACTIVE'", Integer.class, username) != 1)
            throw conflict("Tài khoản học viên không hoạt động.");
    }
    public static boolean onLeave(JdbcTemplate db,String username) {
        return db.queryForObject("SELECT count(*) FROM students WHERE username=? AND status='On Leave'",Integer.class,username)>0;
    }
    public static void requirePaymentAllowed(JdbcTemplate db,String username) {
        requireAccount(db,username);
        if(onLeave(db,username))throw conflict("Hồ sơ đang bảo lưu. Trung tâm phải xác nhận đăng ký trước khi thanh toán.");
    }
    public static String linkedStudent(JdbcTemplate db, String username) {
        return db.queryForList("SELECT student_id FROM students WHERE username=? FOR UPDATE", String.class, username)
                .stream().findFirst().orElse(null);
    }
    public static void requireNoUnlinkedMatch(JdbcTemplate db, String username) {
        if (db.queryForObject("SELECT count(*) FROM students s JOIN users u ON u.username=? WHERE s.username IS NULL AND s.email IS NOT NULL AND (lower(trim(s.email))=lower(trim(u.email)) OR lower(trim(s.email))=lower(trim(u.contact_email)))", Integer.class, username) > 0
                && db.queryForObject("SELECT count(*) FROM students WHERE username=?", Integer.class, username)==0)
            throw conflict("Có hồ sơ học viên cùng email. Liên hệ trung tâm để xác minh và liên kết tài khoản trước khi đăng ký.");
    }
    public static Map<String,BigDecimal> requirements(JdbcTemplate db,String classId) {
        Map<String,BigDecimal> result=new TreeMap<>();
        db.query("SELECT target_type,required_target FROM class_target_requirements WHERE class_id=?", rs -> {result.put(rs.getString(1),rs.getBigDecimal(2));},classId);
        return result;
    }
    private static void score(String course,String type,BigDecimal v) {
        if(v==null || v.signum()<0 || v.compareTo(new BigDecimal("999999.99"))>0 || v.stripTrailingZeros().scale()>2 || type.length()>40 || type.isBlank())
            throw conflict("Mục tiêu học tập không hợp lệ: "+type);
        String[] range=switch(
            CourseProgram.canonicalCourseId(course) + ":" + type
        ) {
            case "course-ielts:OVERALL_BAND" -> new String[]{"0","9","0.5"};
            case "course-toeic:LR_TOTAL" -> new String[]{"10","990","5"};
            case "course-toeic:SW_TOTAL" -> new String[]{"0","400","10"};
            case "course-sat:TOTAL" -> new String[]{"400","1600","10"};
            case "course-toefl:OVERALL_1_6" -> new String[]{"1","6","0.5"};
            default -> null;
        };
        if(range!=null && (v.compareTo(new BigDecimal(range[0]))<0 || v.compareTo(new BigDecimal(range[1]))>0 || v.subtract(new BigDecimal(range[0])).remainder(new BigDecimal(range[2])).signum()!=0))
            throw conflict("Mục tiêu ngoài thang điểm hoặc sai bước điểm: "+type);
    }
    public static void validate(JdbcTemplate db,String username,List<String> classIds,String targets,boolean beforePayment) {
        validate(db,username,classIds,targets,beforePayment,null);
    }
    public static void validate(JdbcTemplate db,String username,List<String> classIds,String targets,boolean beforePayment,String orderId) {
        requireAccount(db,username);
        requireNoUnlinkedMatch(db,username);
        for(String id:classIds.stream().distinct().sorted().toList()) db.queryForObject("SELECT class_id FROM classes WHERE class_id=? FOR UPDATE",String.class,id);
        String student=linkedStudent(db,username);
        Set<String> courses=new HashSet<>();
        for(String id:classIds) {
            var c=db.queryForMap("SELECT course_id,status,start_date FROM classes WHERE class_id=?",id);
            String course=(String)c.get("course_id");courses.add(course);
            if(beforePayment && (!"READY".equals(c.get("status")) || LocalDate.parse(c.get("start_date").toString()).isBefore(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))))
                throw conflict("Lớp không còn nhận thanh toán đăng ký mới.");
            if(!beforePayment && !Set.of("READY","RUNNING").contains(c.get("status")))throw conflict("Lớp không còn nhận ghi danh.");
            if(beforePayment) {
                if(db.queryForObject("SELECT count(*) FROM classes c JOIN courses co ON co.course_id=c.course_id WHERE c.class_id=? AND c.storefront_open AND co.published AND co.status='ACTIVE'",Integer.class,id)!=1)
                    throw conflict("Lớp đã đóng đăng ký.");
                if(db.queryForObject("SELECT count(*) FROM storefront_order_items i JOIN storefront_orders o ON o.order_id=i.order_id JOIN class_sessions q ON q.class_id=i.class_id AND q.status='PLANNED' JOIN class_sessions p ON p.class_id=? AND p.status='PLANNED' AND p.date=q.date AND p.start_time<q.end_time AND p.end_time>q.start_time WHERE o.username=? AND o.order_id IS DISTINCT FROM ? AND "+RESERVED,Integer.class,id,username,orderId)>0)
                    throw conflict("Lịch học trùng với đơn đăng ký khác đang giữ chỗ.");
                if(student!=null && db.queryForObject("SELECT count(*) FROM class_students WHERE student_id=? AND class_id=? AND status='ACTIVE'",Integer.class,student,id)>0)
                    throw conflict("Bạn đã ghi danh vào lớp này. Liên hệ trung tâm để xử lý đơn.");
            }
            Map<String,BigDecimal> supplied=readTargets(db,targets,course);
            supplied.forEach((type,v)->score(course,type,v));
            // A linked student's own targets are authoritative. The class minimum
            // captured in the order is not consent to silently upgrade personal targets.
            Map<String,BigDecimal> effective=student==null?new HashMap<>(supplied):new HashMap<>();
            if (student != null) {
                String canonicalCourse =
                        CourseProgram.canonicalCourseId(course);

                db.query(
                    """
                    SELECT target_type, target_value
                    FROM student_targets
                    WHERE student_id = ?
                    AND course_id = ?
                    """,
                    rs -> {
                        effective.merge(
                            rs.getString(1),
                            rs.getBigDecimal(2),
                            BigDecimal::max
                        );
                    },
                    student,
                    canonicalCourse
                );
            }
            requirements(db,id).forEach((type,min)->{
                BigDecimal v=effective.get(type);
                if(v==null || v.compareTo(min)<0)throw conflict("Thiếu mục tiêu hoặc mục tiêu thấp hơn yêu cầu lớp: "+type+" (tối thiểu "+min+"). Yêu cầu lớp đã thay đổi; liên hệ trung tâm.");
                score(course,type,v);
            });
            if(student!=null && db.queryForObject("SELECT count(*) FROM class_sessions p JOIN class_sessions q ON p.date=q.date AND p.start_time<q.end_time AND p.end_time>q.start_time AND q.class_id<>p.class_id JOIN class_students m ON m.class_id=q.class_id JOIN classes c ON c.class_id=q.class_id WHERE p.class_id=? AND p.status='PLANNED' AND q.status='PLANNED' AND m.student_id=? AND m.status='ACTIVE' AND c.status IN ('DRAFT','READY','RUNNING')",Integer.class,id,student)>0)
                throw conflict("Lịch học trùng với lớp đang ghi danh.");
        }
        for(int i=0;i<classIds.size();i++) for(int j=i+1;j<classIds.size();j++)
            if(db.queryForObject("SELECT count(*) FROM class_sessions p JOIN class_sessions q ON p.date=q.date AND p.start_time<q.end_time AND p.end_time>q.start_time WHERE p.class_id=? AND q.class_id=? AND p.status='PLANNED' AND q.status='PLANNED'",Integer.class,classIds.get(i),classIds.get(j))>0)
                throw conflict("Các lớp trong cùng đơn bị trùng lịch.");
        for(String course:db.queryForList("SELECT jsonb_object_keys(?::jsonb)",String.class,targets))
            if(!courses.contains(course))throw conflict("Mục tiêu không thuộc khóa học trong đơn.");
    }
    private static Map<String,BigDecimal> readTargets(JdbcTemplate db,String targets,String course) {
        Map<String,BigDecimal> result=new HashMap<>();
        db.query("SELECT key,value FROM jsonb_each_text(COALESCE(?::jsonb -> ?, '{}'::jsonb))",rs->{
            try {result.put(rs.getString(1),new BigDecimal(rs.getString(2)));}catch(RuntimeException ex){throw conflict("Mục tiêu không hợp lệ.");}
        },targets,course);
        return result;
    }
    public static Map<String,Map<String,BigDecimal>> snapshot(JdbcTemplate db,List<StoreDtos.CartRow> rows) {
        Map<String,Map<String,BigDecimal>> targets=new TreeMap<>();
        for(var row:rows) targets.put(row.courseId(),requirements(db,row.classId()));
        return targets;
    }
    public static String orderTargets(JdbcTemplate db,String orderId) {
        return db.queryForObject("SELECT learning_targets::text FROM storefront_orders WHERE order_id=?",String.class,orderId);
    }
    public static List<String> orderClasses(JdbcTemplate db,String orderId) {
        return db.queryForList("SELECT class_id FROM storefront_order_items WHERE order_id=? ORDER BY class_id",String.class,orderId);
    }
    public static String ensureStudent(JdbcTemplate db,String username,String orderId) {
        String student=linkedStudent(db,username);
        if(student==null) {
            student="web-"+UUID.randomUUID();
            db.update("INSERT INTO students(student_id,student_code,full_name,phone,email,status,username) SELECT ?,?,COALESCE(display_name,username),phone,COALESCE(contact_email,email),'Active',username FROM users WHERE username=?",student,"GK-"+UUID.randomUUID().toString().substring(0,20),username);
        }
        db.update("INSERT INTO audit_logs(audit_log_id,username,action,entity_type,entity_id,description) SELECT ?,?,'REACTIVATE_STUDENT','STUDENT',student_id,'Reactivated during store enrollment from '||status FROM students WHERE student_id=? AND status IN ('Graduated','On Leave')","audit-"+UUID.randomUUID(),username,student);
        db.update("UPDATE students SET status='Active' WHERE student_id=? AND status IN ('Graduated','On Leave')",student);
        String targets = orderTargets(db, orderId);

        List<String> orderCourses = db.queryForList(
            """
            SELECT DISTINCT course_id
            FROM storefront_order_items
            WHERE order_id = ?
            """,
            String.class,
            orderId
        );

        for (String course : orderCourses) {
            String canonicalCourse =
                    CourseProgram.canonicalCourseId(course);

            Map<String, BigDecimal> courseTargets =
                    readTargets(db, targets, course);

            for (var entry : courseTargets.entrySet()) {
                db.update(
                    """
                    INSERT INTO student_targets (
                        student_target_id,
                        student_id,
                        course_id,
                        target_type,
                        target_value
                    )
                    VALUES (?, ?, ?, ?, ?)

                    ON CONFLICT (
                        student_id,
                        course_id,
                        target_type
                    )
                    DO NOTHING
                    """,
                    "target-" + UUID.randomUUID(),
                    student,
                    canonicalCourse,
                    entry.getKey(),
                    entry.getValue()
                );
            }
        }
        return student;
    }
    /** Structured data for the website and Admin; keep legacy acknowledgement text for validation. */
    public static List<ProgramWarning> sameProgramWarningDetails(
            JdbcTemplate db, String studentId, String newClassId) {
        if (studentId == null) return List.of();

        var selected = db.queryForMap(
                "SELECT class_id,class_code,name,course_id FROM classes WHERE class_id=?", newClassId);
        String selectedCourseId = (String) selected.get("course_id");
        String selectedCode = (String) selected.get("class_code");
        String selectedName = (String) selected.get("name");

        List<Map<String, Object>> activeClasses = db.queryForList("""
                SELECT c.class_id,c.class_code,c.name,c.course_id
                FROM class_students cs
                JOIN classes c ON c.class_id=cs.class_id
                WHERE cs.student_id=? AND cs.status='ACTIVE'
                  AND c.status IN ('DRAFT','READY','RUNNING') AND c.class_id<>?
                ORDER BY c.class_code,c.class_id
                """, studentId, newClassId);
        List<ProgramWarning> warnings = new ArrayList<>();
        Map<String, BigDecimal> newTargets = requirements(db, newClassId);
        for (Map<String, Object> current : activeClasses) {
            String currentCourseId = (String) current.get("course_id");
            if (!CourseProgram.sameProgram(currentCourseId, selectedCourseId)) continue;

            Map<String, BigDecimal> oldTargets = requirements(db, (String) current.get("class_id"));
            String message = "Bạn đang học lớp " + current.get("class_code")
                    + " (Target: " + oldTargets + "). "
                    + "Lớp đăng ký mới " + selectedCode
                    + " (Target: " + newTargets + ") "
                    + "thuộc cùng chương trình đào tạo.";

            warnings.add(new ProgramWarning(
                    message,
                    CourseProgram.canonicalCourseId(selectedCourseId),
                    (String) current.get("class_code"),
                    (String) current.get("name"),
                    oldTargets,
                    selectedCode,
                    selectedName,
                    newTargets));
        }
        return warnings;
    }

    /** Keep the exact acknowledgement contract used by checkout, Admin and class assignment. */
    public static List<String> sameProgramWarnings(
            JdbcTemplate db, String studentId, String newClassId) {
        return sameProgramWarningDetails(db, studentId, newClassId)
                .stream().map(ProgramWarning::acknowledgement).toList();
    }
    public static void validateAmount(BigDecimal amount) {
        try {long value=amount.longValueExact();if(value<1000||value>9999999999L)throw conflict("Học phí nằm ngoài phạm vi thanh toán trực tuyến.");}
        catch(ArithmeticException ex){throw conflict("Học phí phải là số VND nguyên.");}
    }
}
