package com.schooldesk.attendance;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

/** Session-based attendance for England. The prototype's daily attendance API remains available. */
@RestController
@RequestMapping("/api/england-attendance")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER')")
public class EnglandAttendanceController {
    private static final Set<String> CODES = Set.of(
            "/", "\\", "L", "K", "V", "P", "W", "B", "C1", "M", "J1", "S", "X", "C2", "D", "C",
            "T", "R", "I", "E", "Q", "Y1", "Y2", "Y3", "Y4", "Y5", "Y6", "Y7", "G", "N", "O", "U", "Z", "#");
    private static final Set<String> NOTES_REQUIRED = Set.of("K", "V", "P", "W", "B", "Y7");

    private final JdbcTemplate jdbc;
    private final SchoolCalendarController calendar;

    public EnglandAttendanceController(JdbcTemplate jdbc, SchoolCalendarController calendar) {
        this.jdbc = jdbc;
        this.calendar = calendar;
    }

    public record SessionMark(@NotBlank @Size(max = 32) String studentId,
            @NotBlank @Size(max = 2) String session, @NotBlank @Size(max = 2) String code,
            @Size(max = 200) String note, @Size(max = 500) String amendmentReason) { }
    public record AttendanceBatch(@NotNull LocalDate date,
            @NotEmpty @Size(max = 10000) List<@NotNull @Valid SessionMark> marks) { }

    @GetMapping
    public List<Map<String, Object>> roster(@RequestParam LocalDate date,
            @RequestParam @NotBlank String grade,
            @RequestParam(defaultValue = "") String className) {
        if (grade.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a year group to load the register.");
        return jdbc.queryForList("""
                SELECT s.student_id AS studentId, s.student_name AS studentName, s.grade,
                       s.class_name AS className, am.code AS amCode, am.note AS amNote,
                       pm.code AS pmCode, pm.note AS pmNote
                FROM students s
                LEFT JOIN england_attendance_sessions am ON am.student_id=s.student_id
                    AND am.attendance_date=? AND am.session_code='AM'
                LEFT JOIN england_attendance_sessions pm ON pm.student_id=s.student_id
                    AND pm.attendance_date=? AND pm.session_code='PM'
                WHERE s.status='Enrolled' AND s.grade=? AND (?='' OR s.class_name=?)
                ORDER BY s.class_name, s.student_name, s.student_id LIMIT 5001
                """, date, date, grade.trim(), className.trim(), className.trim());
    }

    @GetMapping("/summary")
    public List<Map<String, Object>> summary(@RequestParam LocalDate date) {
        return jdbc.queryForList("""
                SELECT session_code AS session, code, COUNT(*) AS total
                FROM england_attendance_sessions WHERE attendance_date=?
                GROUP BY session_code, code ORDER BY session_code, code
                """, date);
    }

    @GetMapping("/amendments")
    public List<Map<String, Object>> amendments(@RequestParam LocalDate date) {
        return jdbc.queryForList("""
                SELECT h.student_id AS studentId, s.student_name AS studentName,
                       h.session_code AS session, h.previous_code AS previousCode,
                       h.new_code AS newCode, h.previous_note AS previousNote, h.new_note AS newNote,
                       h.reason, h.changed_by AS changedBy,
                       h.changed_at AS changedAt
                FROM england_attendance_amendments h
                JOIN students s ON s.student_id=h.student_id
                WHERE h.attendance_date=?
                ORDER BY h.changed_at DESC, s.student_name
                """, date);
    }

    @GetMapping("/report")
    public Map<String, Object> report(@RequestParam LocalDate from, @RequestParam LocalDate to,
            @RequestParam(defaultValue = "") String grade,
            @RequestParam(defaultValue = "") String className) {
        if (from.isAfter(to))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The start date must be on or before the end date.");
        if (ChronoUnit.DAYS.between(from, to) > 366)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a date range of no more than 367 days.");
        List<Map<String, Object>> byCode = jdbc.queryForList("""
                SELECT a.session_code AS session, a.code, COUNT(*) AS total
                FROM england_attendance_sessions a
                JOIN students s ON s.student_id=a.student_id
                WHERE a.attendance_date BETWEEN ? AND ?
                  AND (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                GROUP BY a.session_code, a.code ORDER BY a.session_code, a.code
                """, from, to, grade.trim(), grade.trim(), className.trim(), className.trim());
        List<Map<String, Object>> byStudent = jdbc.queryForList("""
                SELECT s.student_id AS studentId, s.student_name AS studentName, s.grade,
                       s.class_name AS className, s.status,
                       COUNT(a.student_id) AS recordedSessions,
                       COALESCE(SUM(a.code IN ('L','K','V','P','W','B') OR a.code='/' OR a.code=CHAR(92)),0) AS attending,
                       COALESCE(SUM(a.code IN ('C1','M','J1','S','C2','C','T','R','I','E')),0) AS authorisedAbsence,
                       COALESCE(SUM(a.code IN ('G','N','O','U')),0) AS unauthorisedAbsence,
                       COALESCE(SUM(a.code IN ('D','Q','Y1','Y2','Y3','Y4','Y5','Y6','Y7','X')),0) AS notPossible,
                       COALESCE(SUM(a.code IN ('Z','#')),0) AS administrative
                FROM students s
                LEFT JOIN england_attendance_sessions a ON a.student_id=s.student_id
                    AND a.attendance_date BETWEEN ? AND ?
                WHERE (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                GROUP BY s.student_id, s.student_name, s.grade, s.class_name, s.status
                HAVING COUNT(a.student_id)>0
                ORDER BY s.grade, s.class_name, s.student_name LIMIT 5001
                """, from, to, grade.trim(), grade.trim(), className.trim(), className.trim());
        return Map.of("from", from, "to", to, "byCode", byCode, "byStudent", byStudent,
                "calendar", calendar.expectedSessions(from, to));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasAnyRole('ADMIN','REGISTRAR')")
    @Transactional
    public Map<String, Object> save(@Valid @RequestBody AttendanceBatch batch, Authentication actor) {
        Set<String> uniqueMarks = new HashSet<>();
        Set<String> studentIds = new HashSet<>();
        for (SessionMark mark : batch.marks()) {
            if (!Set.of("AM", "PM").contains(mark.session()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose AM or PM for each mark.");
            if (!CODES.contains(mark.code()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a current England attendance code.");
            if (!uniqueMarks.add(mark.studentId() + "|" + mark.session()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A student can only have one mark per session in a save.");
            studentIds.add(mark.studentId());
            if (NOTES_REQUIRED.contains(mark.code()) && (mark.note() == null || mark.note().isBlank()))
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Add a short activity or unavoidable-cause note for code " + mark.code() + ".");
        }
        String placeholders = studentIds.stream().map(ignored -> "?").collect(Collectors.joining(","));
        Integer found = jdbc.queryForObject("SELECT COUNT(*) FROM students WHERE status='Enrolled' AND student_id IN (" + placeholders + ")",
                Integer.class, studentIds.toArray());
        if (found == null || found != studentIds.size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "One or more IDs are not current enrolled students. Reload the register.");

        int saved = 0;
        for (SessionMark mark : batch.marks()) {
            List<Map<String, Object>> existing = jdbc.queryForList("""
                    SELECT code, note FROM england_attendance_sessions
                    WHERE student_id=? AND attendance_date=? AND session_code=?
                    """, mark.studentId(), batch.date(), mark.session());
            if (existing.isEmpty()) {
                jdbc.update("""
                        INSERT INTO england_attendance_sessions
                            (student_id, attendance_date, session_code, code, note, marked_by, updated_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, mark.studentId(), batch.date(), mark.session(), mark.code(), cleanNote(mark.note()), actor.getName(), actor.getName());
                jdbc.update("""
                        INSERT INTO audit_events (actor_username, action, resource_type, resource_id)
                        VALUES (?, 'MARK', 'ENGLAND_ATTENDANCE', ?)
                        """, actor.getName(), mark.studentId() + ":" + batch.date() + ":" + mark.session());
                saved++;
            } else {
                String previousCode = (String) existing.get(0).get("code");
                String previousNote = (String) existing.get(0).get("note");
                boolean codeChanged = !previousCode.equals(mark.code());
                boolean noteChanged = !Objects.equals(previousNote, cleanNote(mark.note()));
                if (codeChanged || noteChanged) {
                if (mark.amendmentReason() == null || mark.amendmentReason().isBlank())
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter why an existing register mark or its note is being amended.");
                jdbc.update("""
                        INSERT INTO england_attendance_amendments
                            (student_id, attendance_date, session_code, previous_code, new_code,
                             previous_note, new_note, reason, changed_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, mark.studentId(), batch.date(), mark.session(), previousCode, mark.code(),
                        previousNote, cleanNote(mark.note()), mark.amendmentReason().trim(), actor.getName());
                jdbc.update("""
                        UPDATE england_attendance_sessions SET code=?, note=?, updated_by=?
                        WHERE student_id=? AND attendance_date=? AND session_code=?
                        """, mark.code(), cleanNote(mark.note()), actor.getName(), mark.studentId(), batch.date(), mark.session());
                jdbc.update("""
                        INSERT INTO audit_events (actor_username, action, resource_type, resource_id)
                        VALUES (?, 'AMEND', 'ENGLAND_ATTENDANCE', ?)
                        """, actor.getName(), mark.studentId() + ":" + batch.date() + ":" + mark.session());
                saved++;
                }
            }
        }
        return Map.of("date", batch.date(), "saved", saved);
    }

    private static String cleanNote(String note) {
        return note == null || note.isBlank() ? null : note.trim();
    }
}
