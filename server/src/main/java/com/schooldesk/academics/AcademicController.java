package com.schooldesk.academics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/academics")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','TEACHER','CLASS_MANAGER')")
public class AcademicController {
    private final JdbcTemplate jdbc;
    private final String schoolName;

    public AcademicController(JdbcTemplate jdbc,
            @Value("${schooldesk.school-name:Sample School}") String schoolName) {
        this.jdbc = jdbc;
        this.schoolName = schoolName;
    }

    public record TermRequest(@NotBlank @Size(max=100) String termName,
            @NotNull LocalDate startDate, @NotNull LocalDate endDate, boolean active) { }
    public record SubjectRequest(@NotBlank @Size(max=20) String grade,
            @NotBlank @Size(max=80) String subjectName) { }
    public record AssignmentRequest(long classId, long subjectId,
            @NotBlank @Size(max=80) String teacherUsername) { }
    public record MarkInput(@NotBlank @Size(max=32) String studentId,
            @NotNull @DecimalMin("0.00") @DecimalMax("100000.00") BigDecimal score) { }
    public record MarkBatch(long classId, long subjectId, long termId,
            @NotNull @DecimalMin("0.01") @DecimalMax("100000.00") BigDecimal maximumScore,
            @NotEmpty @Size(max=5000) List<@NotNull @Valid MarkInput> marks) { }
    public record PublishRequest(long classId, long termId) { }

    @GetMapping("/terms")
    public List<Map<String,Object>> terms() {
        return jdbc.queryForList("""
                SELECT id, term_name AS termName, start_date AS startDate,
                       end_date AS endDate, active
                FROM academic_terms ORDER BY start_date DESC, id DESC
                """);
    }

    @PostMapping("/terms")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> createTerm(@Valid @RequestBody TermRequest request, Authentication actor) {
        String name = request.termName().trim();
        if (request.endDate().isBefore(request.startDate()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The term end date must be after its start date.");
        try {
            jdbc.update("INSERT INTO academic_terms (term_name,start_date,end_date,active,created_by) VALUES (?,?,?,?,?)",
                    name, request.startDate(), request.endDate(), request.active(), actor.getName());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A term with that name already exists.");
        }
        audit(actor, "CREATE", "ACADEMIC_TERM", name);
        return jdbc.queryForMap("SELECT id,term_name AS termName,start_date AS startDate,end_date AS endDate,active FROM academic_terms WHERE term_name=?", name);
    }

    @GetMapping("/subjects")
    public List<Map<String,Object>> subjects(@RequestParam(defaultValue="") String grade) {
        return jdbc.queryForList("""
                SELECT id, grade, subject_name AS subjectName, active
                FROM subjects WHERE active=TRUE AND (?='' OR grade=?)
                ORDER BY grade,subject_name
                """, grade.trim(), grade.trim());
    }

    @PostMapping("/subjects")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String,Object> createSubject(@Valid @RequestBody SubjectRequest request, Authentication actor) {
        String grade = request.grade().trim();
        String name = request.subjectName().trim();
        try {
            jdbc.update("INSERT INTO subjects (grade,subject_name,created_by) VALUES (?,?,?)", grade, name, actor.getName());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That subject is already set up for this grade.");
        }
        audit(actor, "CREATE", "SUBJECT", grade + " / " + name);
        return jdbc.queryForMap("SELECT id,grade,subject_name AS subjectName,active FROM subjects WHERE grade=? AND subject_name=?", grade, name);
    }

    @GetMapping("/classes")
    public List<Map<String,Object>> classes(Authentication actor) {
        boolean manager = hasRole(actor, "CLASS_MANAGER");
        boolean teacher = hasRole(actor, "TEACHER");
        String restriction = manager
                ? " AND c.class_manager_username=?"
                : teacher ? " AND EXISTS (SELECT 1 FROM teaching_assignments a WHERE a.class_id=c.id AND a.teacher_username=? AND a.active=TRUE)" : "";
        Object[] args = manager || teacher ? new Object[]{actor.getName()} : new Object[]{};
        return jdbc.queryForList("""
                SELECT c.id AS classId,c.grade,c.class_name AS className,
                       c.class_manager_username AS classManagerUsername,
                       u.display_name AS classManagerName
                FROM school_classes c LEFT JOIN app_users u ON u.username=c.class_manager_username
                WHERE c.active=TRUE
                """ + restriction + " ORDER BY c.grade,c.class_name", args);
    }

    @GetMapping("/staff-options")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    public List<Map<String,Object>> staffOptions() {
        return jdbc.queryForList("""
                SELECT username,display_name AS displayName,role
                FROM app_users WHERE enabled=TRUE AND role IN ('TEACHER','CLASS_MANAGER')
                ORDER BY display_name
                """);
    }

    @PostMapping("/assignments")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String,Object> assignTeacher(@Valid @RequestBody AssignmentRequest request, Authentication actor) {
        Map<String,Object> context = classAndSubject(request.classId(), request.subjectId());
        String username = request.teacherUsername().trim().toLowerCase();
        Integer eligible = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=? AND enabled=TRUE AND role='TEACHER'", Integer.class, username);
        if (eligible == null || eligible == 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an enabled teacher account.");
        jdbc.update("""
                INSERT INTO teaching_assignments (class_id,subject_id,teacher_username,assigned_by,active)
                VALUES (?,?,?,?,TRUE)
                ON DUPLICATE KEY UPDATE teacher_username=VALUES(teacher_username),assigned_by=VALUES(assigned_by),active=TRUE
                """, request.classId(), request.subjectId(), username, actor.getName());
        audit(actor, "ASSIGN", "TEACHING_ASSIGNMENT", request.classId() + ":" + request.subjectId());
        Map<String,Object> result = new LinkedHashMap<>(context);
        result.put("teacherUsername", username);
        return result;
    }

    @PostMapping("/class-manager")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    public Map<String,Object> assignClassManager(@Valid @RequestBody ManagerAssignmentRequest request, Authentication actor) {
        String username = request.username() == null || request.username().isBlank() ? null : request.username().trim().toLowerCase();
        if (username != null) {
            Integer eligible = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=? AND enabled=TRUE AND role='CLASS_MANAGER'", Integer.class, username);
            if (eligible == null || eligible == 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an enabled class manager account.");
        }
        int changed = jdbc.update("UPDATE school_classes SET class_manager_username=? WHERE id=? AND active=TRUE", username, request.classId());
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Active class not found.");
        audit(actor, "ASSIGN", "CLASS_MANAGER", request.classId() + ":" + (username == null ? "unassigned" : username));
        return Map.of("classId", request.classId(), "username", username == null ? "" : username);
    }

    public record ManagerAssignmentRequest(long classId, String username) { }

    @GetMapping("/assignments")
    public List<Map<String,Object>> assignments(@RequestParam(required=false) Long classId,
            Authentication actor) {
        boolean manager = hasRole(actor, "CLASS_MANAGER");
        boolean teacher = hasRole(actor, "TEACHER");
        String restriction = manager
                ? " AND c.class_manager_username=?"
                : teacher ? " AND a.teacher_username=?" : "";
        Object[] args;
        if (classId != null && (manager || teacher)) args = new Object[]{actor.getName(), classId};
        else if (classId != null) args = new Object[]{classId};
        else if (manager || teacher) args = new Object[]{actor.getName()};
        else args = new Object[]{};
        String classFilter = classId == null ? "" : " AND c.id=?";
        return jdbc.queryForList("""
                SELECT a.id,c.id AS classId,c.grade,c.class_name AS className,
                       s.id AS subjectId,s.subject_name AS subjectName,
                       a.teacher_username AS teacherUsername,u.display_name AS teacherName
                FROM teaching_assignments a
                JOIN school_classes c ON c.id=a.class_id
                JOIN subjects s ON s.id=a.subject_id
                JOIN app_users u ON u.username=a.teacher_username
                WHERE a.active=TRUE AND c.active=TRUE
                """ + restriction + classFilter + " ORDER BY c.grade,c.class_name,s.subject_name", args);
    }

    @GetMapping("/roster")
    public List<Map<String,Object>> roster(@RequestParam long classId,
            @RequestParam long subjectId, @RequestParam long termId, Authentication actor) {
        classAndSubject(classId, subjectId);
        requireTeacherAssignment(classId, subjectId, actor);
        requireActiveTerm(termId);
        return jdbc.queryForList("""
                SELECT st.student_id AS studentId,st.student_name AS studentName,
                       m.score,m.maximum_score AS maximumScore,
                       COALESCE(m.submitted,FALSE) AS submitted
                FROM students st
                JOIN school_classes c ON c.id=? AND st.grade=c.grade AND st.class_name=c.class_name
                LEFT JOIN student_marks m ON m.student_id=st.student_id AND m.subject_id=? AND m.term_id=? AND m.class_id=c.id
                WHERE st.status='Enrolled' AND c.active=TRUE
                ORDER BY st.student_name,st.student_id LIMIT 5001
                """, classId, subjectId, termId);
    }

    @PostMapping("/marks")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','TEACHER','CLASS_MANAGER')")
    @Transactional
    public Map<String,Object> saveMarks(@Valid @RequestBody MarkBatch batch, Authentication actor) {
        classAndSubject(batch.classId(), batch.subjectId());
        requireTeacherAssignment(batch.classId(), batch.subjectId(), actor);
        requireActiveTerm(batch.termId());
        Set<String> ids = new HashSet<>();
        for (MarkInput mark : batch.marks()) {
            if (mark.score().compareTo(batch.maximumScore()) > 0)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A mark cannot be greater than the maximum score.");
            if (!ids.add(mark.studentId()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A student appears more than once in this mark save.");
        }
        String placeholders = ids.stream().map(ignored -> "?").collect(java.util.stream.Collectors.joining(","));
        Object[] studentArgs = ids.toArray();
        Integer matching = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students st JOIN school_classes c ON c.id=?
                WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name
                  AND st.student_id IN (
                """ + placeholders + ")", Integer.class, concat(new Object[]{batch.classId()}, studentArgs));
        if (matching == null || matching != ids.size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reload the roster. One or more students are no longer enrolled in this class.");
        Integer locked = jdbc.queryForObject("""
                SELECT COUNT(*) FROM student_marks WHERE class_id=? AND subject_id=? AND term_id=?
                  AND submitted=TRUE AND student_id IN (
                """ + placeholders + ")", Integer.class, concat(new Object[]{batch.classId(), batch.subjectId(), batch.termId()}, studentArgs));
        if (locked != null && locked > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Submitted marks are locked. Ask the administrator to reopen the marks before changing them.");
        for (MarkInput mark : batch.marks()) {
            jdbc.update("""
                    INSERT INTO student_marks (student_id,class_id,subject_id,term_id,score,maximum_score,teacher_username)
                    VALUES (?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE score=VALUES(score),maximum_score=VALUES(maximum_score),
                      teacher_username=VALUES(teacher_username),updated_at=CURRENT_TIMESTAMP
                    """, mark.studentId(), batch.classId(), batch.subjectId(), batch.termId(),
                    mark.score(), batch.maximumScore(), actor.getName());
        }
        audit(actor, "SAVE_DRAFT", "STUDENT_MARKS", batch.classId() + ":" + batch.subjectId() + ":" + batch.termId());
        return Map.of("saved", batch.marks().size(), "submitted", false);
    }

    @PostMapping("/marks/submit")
    @Transactional
    public Map<String,Object> submitMarks(@RequestParam long classId,
            @RequestParam long subjectId, @RequestParam long termId, Authentication actor) {
        requireTeacherAssignment(classId, subjectId, actor);
        requireActiveTerm(termId);
        Long missing = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students st
                JOIN school_classes c ON c.id=?
                LEFT JOIN student_marks m ON m.student_id=st.student_id AND m.class_id=c.id AND m.subject_id=? AND m.term_id=?
                WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name
                  AND (m.student_id IS NULL OR m.submitted=FALSE)
                """, Long.class, classId, subjectId, termId);
        if (missing != null && missing > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Enter a mark for every enrolled student before submitting this subject.");
        int changed = jdbc.update("""
                UPDATE student_marks SET submitted=TRUE,submitted_at=CURRENT_TIMESTAMP
                WHERE class_id=? AND subject_id=? AND term_id=? AND submitted=FALSE
                """, classId, subjectId, termId);
        audit(actor, "SUBMIT", "STUDENT_MARKS", classId + ":" + subjectId + ":" + termId);
        return Map.of("submitted", changed, "message", "Marks submitted to the class manager.");
    }

    @GetMapping("/class-report")
    public Map<String,Object> classReport(@RequestParam long classId,
            @RequestParam long termId, Authentication actor) {
        requireClassManager(classId, actor);
        requireActiveTerm(termId);
        Long subjectCount = jdbc.queryForObject("SELECT COUNT(*) FROM teaching_assignments WHERE class_id=? AND active=TRUE", Long.class, classId);
        List<Map<String,Object>> students = jdbc.queryForList("""
                SELECT st.student_id AS studentId,st.student_name AS studentName,
                       COUNT(DISTINCT a.subject_id) AS subjectCount,
                       COUNT(DISTINCT CASE WHEN m.submitted=TRUE THEN m.subject_id END) AS submittedCount,
                       ROUND(AVG(CASE WHEN m.submitted=TRUE THEN m.score/m.maximum_score*100 END),2) AS averagePercent,
                       rc.id IS NOT NULL AS published
                FROM students st
                JOIN school_classes c ON c.id=?
                LEFT JOIN teaching_assignments a ON a.class_id=c.id AND a.active=TRUE
                LEFT JOIN student_marks m ON m.student_id=st.student_id AND m.class_id=c.id
                    AND m.subject_id=a.subject_id AND m.term_id=?
                LEFT JOIN report_cards rc ON rc.student_id=st.student_id AND rc.term_id=?
                WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name
                GROUP BY st.student_id,st.student_name,rc.id
                ORDER BY st.student_name,st.student_id
                """, classId, termId, termId);
        Long totalStudents = jdbc.queryForObject("SELECT COUNT(*) FROM students st JOIN school_classes c ON c.id=? WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name", Long.class, classId);
        long required = (subjectCount == null ? 0 : subjectCount) * (totalStudents == null ? 0 : totalStudents);
        Long missingPairs = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students st
                JOIN school_classes c ON c.id=? AND st.grade=c.grade AND st.class_name=c.class_name
                CROSS JOIN teaching_assignments a
                LEFT JOIN student_marks m ON m.student_id=st.student_id AND m.class_id=c.id
                    AND m.subject_id=a.subject_id AND m.term_id=?
                WHERE st.status='Enrolled' AND a.class_id=c.id AND a.active=TRUE
                  AND (m.student_id IS NULL OR m.submitted=FALSE)
                """, Long.class, classId, termId);
        long submittedPairs = Math.max(0, required - (missingPairs == null ? 0 : missingPairs));
        return Map.of("classId", classId, "termId", termId,
                "subjectCount", subjectCount == null ? 0 : subjectCount,
                "studentCount", totalStudents == null ? 0 : totalStudents,
                "submittedCount", submittedPairs,
                "ready", required > 0 && (missingPairs == null || missingPairs == 0),
                "students", students);
    }

    @PostMapping("/class-report/publish")
    @Transactional
    public Map<String,Object> publishReportCards(@Valid @RequestBody PublishRequest request, Authentication actor) {
        requireClassManager(request.classId(), actor);
        requireActiveTerm(request.termId());
        Map<String,Object> classInfo = jdbc.queryForMap("SELECT grade,class_name AS className FROM school_classes WHERE id=? AND active=TRUE", request.classId());
        Long subjectCount = jdbc.queryForObject("SELECT COUNT(*) FROM teaching_assignments WHERE class_id=? AND active=TRUE", Long.class, request.classId());
        if (subjectCount == null || subjectCount == 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Assign subjects and teachers to this class before preparing report cards.");
        Long studentCount = jdbc.queryForObject("SELECT COUNT(*) FROM students st JOIN school_classes c ON c.id=? WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name", Long.class, request.classId());
        if (studentCount == null || studentCount == 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This class has no enrolled students yet.");
        Long missing = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students st
                JOIN school_classes c ON c.id=?
                CROSS JOIN teaching_assignments a
                LEFT JOIN student_marks m ON m.student_id=st.student_id AND m.class_id=c.id
                    AND m.subject_id=a.subject_id AND m.term_id=?
                WHERE a.class_id=c.id AND a.active=TRUE AND st.status='Enrolled'
                  AND st.grade=c.grade AND st.class_name=c.class_name
                  AND (m.student_id IS NULL OR m.submitted=FALSE)
                """, Long.class, request.classId(), request.termId());
        if (missing != null && missing > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Some subject marks are not submitted yet. Review the class report and try again.");
        jdbc.update("""
                INSERT INTO report_cards (student_id,class_id,term_id,prepared_by)
                SELECT st.student_id,c.id,?,?
                FROM students st JOIN school_classes c ON c.id=?
                WHERE st.status='Enrolled' AND st.grade=c.grade AND st.class_name=c.class_name
                ON DUPLICATE KEY UPDATE prepared_by=VALUES(prepared_by),prepared_at=CURRENT_TIMESTAMP
                """, request.termId(), actor.getName(), request.classId());
        audit(actor, "PUBLISH", "REPORT_CARDS", request.classId() + ":" + request.termId());
        return Map.of("published", studentCount, "grade", classInfo.get("grade"), "className", classInfo.get("className"));
    }

    @GetMapping("/report-card")
    public Map<String,Object> reportCard(@RequestParam @NotBlank String studentId,
            @RequestParam long termId, Authentication actor) {
        Map<String,Object> card;
        try {
            card = jdbc.queryForMap("""
                    SELECT rc.id,rc.prepared_by AS preparedBy,rc.prepared_at AS preparedAt,
                           st.student_id AS studentId,st.student_name AS studentName,st.grade,
                           st.class_name AS className,t.term_name AS termName,
                           t.start_date AS startDate,t.end_date AS endDate
                    FROM report_cards rc JOIN students st ON st.student_id=rc.student_id
                    JOIN academic_terms t ON t.id=rc.term_id
                    WHERE rc.student_id=? AND rc.term_id=?
                    """, studentId.trim(), termId);
        } catch (org.springframework.dao.EmptyResultDataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This report card has not been prepared yet.");
        }
        long classId = jdbc.queryForObject("SELECT class_id FROM report_cards WHERE student_id=? AND term_id=?", Long.class, studentId.trim(), termId);
        requireClassManager(classId, actor);
        card.put("schoolName", schoolName);
        card.put("subjects", jdbc.queryForList("""
                SELECT sub.subject_name AS subjectName,m.score,m.maximum_score AS maximumScore,
                       ROUND(m.score/m.maximum_score*100,2) AS percent,m.teacher_username AS teacherUsername
                FROM student_marks m JOIN subjects sub ON sub.id=m.subject_id
                WHERE m.student_id=? AND m.term_id=? AND m.submitted=TRUE
                ORDER BY sub.subject_name
                """, studentId.trim(), termId));
        Map<String,Object> totals = jdbc.queryForMap("""
                SELECT SUM(score) AS totalScore,SUM(maximum_score) AS totalMaximum,
                       ROUND(AVG(score/maximum_score*100),2) AS averagePercent
                FROM student_marks WHERE student_id=? AND term_id=? AND submitted=TRUE
                """, studentId.trim(), termId);
        card.putAll(totals);
        return card;
    }

    private Map<String,Object> classAndSubject(long classId, long subjectId) {
        try {
            Map<String,Object> context = jdbc.queryForMap("""
                    SELECT c.id AS classId,c.grade,c.class_name AS className,
                           s.id AS subjectId,s.subject_name AS subjectName,s.grade AS subjectGrade
                    FROM school_classes c JOIN subjects s ON s.id=? AND s.grade=c.grade
                    WHERE c.id=? AND c.active=TRUE AND s.active=TRUE
                    """, subjectId, classId);
            return context;
        } catch (org.springframework.dao.EmptyResultDataAccessException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The selected subject does not match this active class.");
        }
    }

    private void requireActiveTerm(long termId) {
        Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM academic_terms WHERE id=? AND active=TRUE", Integer.class, termId);
        if (active == null || active == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an active academic term.");
    }

    private void requireTeacherAssignment(long classId, long subjectId, Authentication actor) {
        if (hasRole(actor,"ADMIN") || hasRole(actor,"REGISTRAR")) return;
        Integer assigned = jdbc.queryForObject("SELECT COUNT(*) FROM teaching_assignments WHERE class_id=? AND subject_id=? AND teacher_username=? AND active=TRUE", Integer.class, classId, subjectId, actor.getName());
        if (assigned == null || assigned == 0) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can enter marks only for your assigned class and subject.");
    }

    private void requireClassManager(long classId, Authentication actor) {
        if (hasRole(actor,"ADMIN") || hasRole(actor,"REGISTRAR")) return;
        Integer assigned = jdbc.queryForObject("SELECT COUNT(*) FROM school_classes WHERE id=? AND class_manager_username=? AND active=TRUE", Integer.class, classId, actor.getName());
        if (assigned == null || assigned == 0) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can prepare report cards only for your assigned class.");
    }

    private boolean hasRole(Authentication actor, String role) {
        return actor.getAuthorities().stream().anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }

    private Object[] concat(Object[] prefix, Object[] suffix) {
        Object[] result = java.util.Arrays.copyOf(prefix, prefix.length + suffix.length);
        System.arraycopy(suffix, 0, result, prefix.length, suffix.length);
        return result;
    }

    private void audit(Authentication actor, String action, String type, String id) {
        jdbc.update("INSERT INTO audit_events (actor_username,action,resource_type,resource_id) VALUES (?,?,?,?)",
                actor.getName(), action, type, id);
    }
}
