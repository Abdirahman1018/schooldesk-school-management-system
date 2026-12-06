package com.schooldesk.students;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/students")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER')")
public class StudentController {
    private final JdbcTemplate jdbc;
    public record StudentPage(List<Map<String, Object>> items, long total, int offset, int limit) { }
    public record StatusChangeRequest(@NotBlank @Size(max = 500) String reason) { }

    public StudentController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping
    public StudentPage list(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String grade,
            @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") int offset) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        int safeOffset = Math.max(0, Math.min(offset, 1_000_000));
        String pattern = "%" + q.trim().replace("%", "\\%").replace("_", "\\_") + "%";
        Long total = jdbc.queryForObject("""
                SELECT COUNT(*) FROM students
                WHERE (? = '' OR student_id LIKE ? OR student_name LIKE ?)
                  AND (? = '' OR grade = ?) AND (? = '' OR status = ?)
                """, Long.class, q.trim(), pattern, pattern, grade.trim(), grade.trim(), status.trim(), status.trim());
        int resultOffset = safeOffset;
        if (total != null && total > 0 && resultOffset >= total)
            resultOffset = (int) (((total - 1) / safeLimit) * safeLimit);
        List<Map<String, Object>> items = jdbc.queryForList("""
                SELECT student_id AS studentId, student_name AS studentName, gender, address,
                       telephone, email, grade, class_name AS className, status,
                       created_at AS createdAt, updated_at AS updatedAt
                FROM students
                WHERE (? = '' OR student_id LIKE ? OR student_name LIKE ?)
                  AND (? = '' OR grade = ?) AND (? = '' OR status = ?)
                ORDER BY student_name, student_id LIMIT ? OFFSET ?
                """, q.trim(), pattern, pattern, grade.trim(), grade.trim(),
                status.trim(), status.trim(), safeLimit, resultOffset);
        return new StudentPage(items, total == null ? 0 : total, resultOffset, safeLimit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> create(@Valid @RequestBody StudentRequest student, Authentication actor) {
        validateStatus(student.status());
        if ("Withdrawn".equals(student.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Create the student as Enrolled or Needs review, then use the reasoned status-change action.");
        validateActiveClass(student.grade(), student.className());
        try {
            jdbc.update("""
                    INSERT INTO students (student_id, student_name, gender, address, telephone,
                      email, grade, class_name, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, student.studentId(), student.studentName(), student.gender(), student.address(),
                    student.telephone(), student.email(), student.grade(), student.className(), student.status());
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That student ID is already in use.");
        }
        audit(actor, "CREATE", student.studentId());
        recordStatusChange(student.studentId(), null, student.status(), "Initial registration", actor);
        return find(student.studentId());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> update(@PathVariable String id, @Valid @RequestBody StudentRequest student, Authentication actor) {
        if (!id.equals(student.studentId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Student ID cannot be changed.");
        validateStatus(student.status());
        Map<String,Object> previous = findForUpdate(id);
        String previousStatus = String.valueOf(previous.get("status"));
        boolean statusChanged = !student.status().equals(previousStatus);
        if (statusChanged && (student.statusChangeReason() == null || student.statusChangeReason().isBlank()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a reason when changing a student's status.");
        String previousGrade = String.valueOf(previous.get("grade"));
        String previousClass = previous.get("className") == null ? null : String.valueOf(previous.get("className"));
        if (!student.grade().equals(previousGrade) || !java.util.Objects.equals(student.className(), previousClass))
            validateActiveClass(student.grade(), student.className());
        int changed = jdbc.update("""
                UPDATE students SET student_name=?, gender=?, address=?, telephone=?, email=?,
                  grade=?, class_name=?, status=? WHERE student_id=?
                """, student.studentName(), student.gender(), student.address(), student.telephone(),
                student.email(), student.grade(), student.className(), student.status(), id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student record not found.");
        audit(actor, "UPDATE", id);
        if (statusChanged) recordStatusChange(id, previousStatus, student.status(), student.statusChangeReason().trim(), actor);
        return find(id);
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> archive(@PathVariable String id, @Valid @RequestBody StatusChangeRequest request, Authentication actor) {
        Map<String, Object> previous = findForUpdate(id);
        String previousStatus = String.valueOf(previous.get("status"));
        if ("Withdrawn".equals(previousStatus))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Student is already marked withdrawn.");
        if (jdbc.update("UPDATE students SET status='Withdrawn' WHERE student_id = ? AND status <> 'Withdrawn'", id) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student record not found.");
        }
        audit(actor, "ARCHIVE", id);
        recordStatusChange(id, previousStatus, "Withdrawn", request.reason().trim(), actor);
        return find(id);
    }

    @GetMapping("/{id}/status-history")
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    public List<Map<String, Object>> statusHistory(@PathVariable String id) {
        return jdbc.queryForList("""
                SELECT c.previous_status AS previousStatus, c.new_status AS newStatus, c.reason,
                       u.display_name AS changedBy, c.changed_at AS changedAt
                FROM student_status_changes c JOIN app_users u ON u.username=c.changed_by
                WHERE c.student_id=?
                ORDER BY c.changed_at DESC, c.id DESC LIMIT 500
                """, id);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return jdbc.queryForMap("""
                SELECT COUNT(*) AS totalStudents,
                       SUM(status = 'Enrolled') AS enrolledStudents,
                       SUM(status = 'Needs review') AS needsReview
                FROM students
                """);
    }

    private Map<String, Object> find(String id) {
        try {
            return jdbc.queryForMap("""
                SELECT student_id AS studentId, student_name AS studentName, gender, address,
                       telephone, email, grade, class_name AS className, status,
                       created_at AS createdAt, updated_at AS updatedAt
                FROM students WHERE student_id = ?
                """, id);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student record not found.");
        }
    }

    private Map<String, Object> findForUpdate(String id) {
        try {
            return jdbc.queryForMap("""
                    SELECT student_id AS studentId, student_name AS studentName, gender, address,
                           telephone, email, grade, class_name AS className, status,
                           created_at AS createdAt, updated_at AS updatedAt
                    FROM students WHERE student_id = ? FOR UPDATE
                    """, id);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Student record not found.");
        }
    }

    private void validateStatus(String status) {
        if (!List.of("Enrolled", "Needs review", "Withdrawn").contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Status must be Enrolled, Needs review, or Withdrawn.");
    }

    private void validateActiveClass(String grade, String className) {
        if (className == null) return;
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM school_classes WHERE grade=? AND class_name=? AND active=TRUE", Integer.class, grade, className);
        if (found == null || found == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose an active class for this grade or leave the class unassigned.");
    }

    private void audit(Authentication actor, String action, String id) {
        jdbc.update("INSERT INTO audit_events (actor_username, action, resource_type, resource_id) VALUES (?, ?, 'STUDENT', ?)",
                actor.getName(), action, id);
    }

    private void recordStatusChange(String id, String previousStatus, String newStatus,
            String reason, Authentication actor) {
        jdbc.update("""
                INSERT INTO student_status_changes
                    (student_id, previous_status, new_status, reason, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, id, previousStatus, newStatus, reason, actor.getName());
    }
}
