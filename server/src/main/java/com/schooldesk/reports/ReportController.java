package com.schooldesk.reports;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/reports")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER')")
public class ReportController {
    private final JdbcTemplate jdbc;
    public ReportController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping("/enrollment")
    public List<Map<String,Object>> enrollment() {
        return jdbc.queryForList("""
                SELECT grade, status, COUNT(*) AS studentCount
                FROM students GROUP BY grade,status ORDER BY grade,status
                """);
    }

    @GetMapping("/attendance")
    public AttendanceReport attendance(
            @RequestParam LocalDate from,
            @RequestParam LocalDate to,
            @RequestParam(defaultValue="") String grade,
            @RequestParam(defaultValue="") String className) {
        long days=ChronoUnit.DAYS.between(from,to);
        if(days<0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Start date must be before or equal to end date.");
        if(days>366) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a date range of one year or less.");
        String selectedGrade=grade.trim();
        String selectedClass=className.trim();
        Map<String,Object> summary=jdbc.queryForMap("""
                SELECT COUNT(*) AS totalMarks,
                       COALESCE(SUM(a.status='Present'),0) AS present,
                       COALESCE(SUM(a.status='Absent'),0) AS absent,
                       COALESCE(SUM(a.status='Late'),0) AS late,
                       COALESCE(SUM(a.status='Excused'),0) AS excused
                FROM attendance_records a JOIN students s ON s.student_id=a.student_id
                WHERE a.attendance_date BETWEEN ? AND ?
                  AND (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                """,from,to,selectedGrade,selectedGrade,selectedClass,selectedClass);
        List<Map<String,Object>> byDay=jdbc.queryForList("""
                SELECT a.attendance_date AS attendanceDate, COUNT(*) AS totalMarks,
                       COALESCE(SUM(a.status='Present'),0) AS present,
                       COALESCE(SUM(a.status='Absent'),0) AS absent,
                       COALESCE(SUM(a.status='Late'),0) AS late,
                       COALESCE(SUM(a.status='Excused'),0) AS excused
                FROM attendance_records a JOIN students s ON s.student_id=a.student_id
                WHERE a.attendance_date BETWEEN ? AND ?
                  AND (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                GROUP BY a.attendance_date ORDER BY a.attendance_date DESC
                """,from,to,selectedGrade,selectedGrade,selectedClass,selectedClass);
        Long total=jdbc.queryForObject("""
                SELECT COUNT(*) FROM attendance_records a JOIN students s ON s.student_id=a.student_id
                WHERE a.attendance_date BETWEEN ? AND ?
                  AND (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                """,Long.class,from,to,selectedGrade,selectedGrade,selectedClass,selectedClass);
        List<Map<String,Object>> records=jdbc.queryForList("""
                SELECT a.attendance_date AS attendanceDate,s.student_id AS studentId,
                       s.student_name AS studentName,s.grade,s.class_name AS className,
                       a.status,a.marked_by AS markedBy
                FROM attendance_records a JOIN students s ON s.student_id=a.student_id
                WHERE a.attendance_date BETWEEN ? AND ?
                  AND (?='' OR s.grade=?) AND (?='' OR s.class_name=?)
                ORDER BY a.attendance_date DESC,s.grade,s.class_name,s.student_name,s.student_id
                LIMIT 5000
                """,from,to,selectedGrade,selectedGrade,selectedClass,selectedClass);
        return new AttendanceReport(summary,byDay,records,total==null?0:total);
    }

    public record AttendanceReport(Map<String,Object> summary,
            List<Map<String,Object>> byDay,
            List<Map<String,Object>> records,
            long totalCount) { }
}
