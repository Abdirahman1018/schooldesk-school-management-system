package com.schooldesk.attendance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/attendance")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER')")
public class AttendanceController {
    private static final Set<String> STATUSES = Set.of("Present", "Absent", "Late", "Excused");
    private final JdbcTemplate jdbc;

    public AttendanceController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record AttendanceMark(@NotBlank @Size(max = 32) String studentId, @NotBlank String status) { }
    public record AttendanceBatch(@NotNull LocalDate date,
            @NotEmpty @Size(max = 5000) List<@NotNull @Valid AttendanceMark> marks) { }

    @GetMapping
    public List<Map<String, Object>> dailyRoster(
            @RequestParam LocalDate date,
            @RequestParam @NotBlank String grade,
            @RequestParam(defaultValue = "") String className) {
        if (grade.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a grade to load attendance.");
        return jdbc.queryForList("""
                SELECT s.student_id AS studentId, s.student_name AS studentName, s.grade,
                       s.class_name AS className, COALESCE(a.status, 'UNMARKED') AS attendanceStatus
                FROM students s
                LEFT JOIN attendance_records a ON a.student_id=s.student_id AND a.attendance_date=?
                WHERE s.status='Enrolled' AND s.grade=? AND (?='' OR s.class_name=?)
                ORDER BY s.class_name, s.student_name, s.student_id LIMIT 5001
                """, date, grade.trim(), className.trim(), className.trim());
    }

    @GetMapping("/summary")
    public Map<String, Object> summary(@RequestParam LocalDate date) {
        return jdbc.queryForMap("""
                SELECT COUNT(*) AS marked,
                       COALESCE(SUM(status='Present'),0) AS present,
                       COALESCE(SUM(status='Absent'),0) AS absent,
                       COALESCE(SUM(status='Late'),0) AS late,
                       COALESCE(SUM(status='Excused'),0) AS excused
                FROM attendance_records WHERE attendance_date=?
                """, date);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> save(@Valid @RequestBody AttendanceBatch batch, Authentication actor) {
        List<AttendanceMark> marks = batch.marks();
        Set<String> ids = new HashSet<>();
        for (AttendanceMark mark : marks) {
            if (!STATUSES.contains(mark.status()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use Present, Absent, Late, or Excused for attendance.");
            if (!ids.add(mark.studentId()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A student can only appear once in an attendance save.");
        }
        String placeholders = ids.stream().map(ignored -> "?").collect(Collectors.joining(","));
        Object[] parameters = ids.toArray();
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE status='Enrolled' AND student_id IN (" + placeholders + ")",
                Integer.class, parameters);
        if (found == null || found != ids.size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "One or more IDs are not active students. Reload the roster and try again.");

        for (AttendanceMark mark : marks) {
            jdbc.update("""
                    INSERT INTO attendance_records (student_id, attendance_date, status, marked_by)
                    VALUES (?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE status=VALUES(status), marked_by=VALUES(marked_by), updated_at=CURRENT_TIMESTAMP
                    """, mark.studentId(), batch.date(), mark.status(), actor.getName());
            jdbc.update("""
                    INSERT INTO audit_events (actor_username, action, resource_type, resource_id)
                    VALUES (?, 'MARK', 'ATTENDANCE', ?)
                    """, actor.getName(), mark.studentId() + ":" + batch.date());
        }
        return Map.of("date", batch.date(), "saved", marks.size());
    }
}
