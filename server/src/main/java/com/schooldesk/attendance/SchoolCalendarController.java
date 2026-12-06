package com.schooldesk.attendance;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** School-configured expected AM/PM sessions for attendance summaries. */
@RestController
@RequestMapping("/api/england-attendance/calendar")
@PreAuthorize("hasAnyRole('ADMIN','REGISTRAR','VIEWER')")
public class SchoolCalendarController {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public SchoolCalendarController(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record CalendarRequest(@NotNull LocalDate startDate, @NotNull LocalDate endDate,
            @NotEmpty List<@NotNull @Min(1) @Max(7) Integer> weekdays,
            @NotBlank @Size(max = 500) String reason) { }
    public record OverrideRequest(@NotNull LocalDate date, boolean amExpected, boolean pmExpected,
            @NotBlank @Size(max = 500) String reason) { }

    @GetMapping
    public Map<String, Object> calendar() {
        Map<String, Object> settings = settings();
        List<Map<String, Object>> overrideRows = jdbc.queryForList("""
                SELECT calendar_date, am_expected, pm_expected, reason,
                       updated_by, updated_at
                FROM school_calendar_overrides ORDER BY calendar_date LIMIT 500
                """);
        List<Map<String, Object>> overrides = overrideRows.stream().map(row -> Map.<String, Object>of(
                "date", ((java.sql.Date) row.get("calendar_date")).toLocalDate(),
                "amExpected", Boolean.TRUE.equals(row.get("am_expected")),
                "pmExpected", Boolean.TRUE.equals(row.get("pm_expected")),
                "reason", row.get("reason") == null ? "" : row.get("reason"),
                "updatedBy", row.get("updated_by"), "updatedAt", row.get("updated_at"))).toList();
        List<Map<String, Object>> history = jdbc.queryForList("""
                SELECT change_reason AS reason, changed_by AS changedBy, changed_at AS changedAt,
                       previous_config AS previousConfig, new_config AS newConfig
                FROM school_calendar_changes ORDER BY changed_at DESC LIMIT 50
                """);
        return Map.of("configured", !settings.isEmpty(), "settings", settings,
                "overrides", overrides, "history", history);
    }

    @GetMapping("/day")
    public Map<String, Object> day(@RequestParam LocalDate date) {
        Map<String, Object> settings = settings();
        if (settings.isEmpty() || date.isBefore((LocalDate) settings.get("startDate"))
                || date.isAfter((LocalDate) settings.get("endDate"))) {
            return Map.of("configured", false, "date", date, "amExpected", false, "pmExpected", false);
        }
        List<Map<String, Object>> override = jdbc.queryForList("""
                SELECT am_expected AS amExpected, pm_expected AS pmExpected
                FROM school_calendar_overrides WHERE calendar_date=?
                """, date);
        if (!override.isEmpty()) {
            return Map.of("configured", true, "date", date,
                    "amExpected", Boolean.TRUE.equals(override.get(0).get("amExpected")),
                    "pmExpected", Boolean.TRUE.equals(override.get(0).get("pmExpected")), "override", true);
        }
        @SuppressWarnings("unchecked")
        List<Integer> weekdays = (List<Integer>) settings.get("weekdays");
        boolean scheduled = weekdays.contains(date.getDayOfWeek().getValue());
        return Map.of("configured", true, "date", date,
                "amExpected", scheduled, "pmExpected", scheduled, "override", false);
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> save(@Valid @RequestBody CalendarRequest request, Authentication actor) {
        validateRange(request.startDate(), request.endDate());
        Set<Integer> uniqueDays = new HashSet<>(request.weekdays());
        if (uniqueDays.size() != request.weekdays().size())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each weekday can only be selected once.");
        List<Integer> days = uniqueDays.stream().sorted().toList();
        Map<String, Object> before = settings();
        Map<String, Object> after = Map.of("startDate", request.startDate(), "endDate", request.endDate(), "weekdays", days);
        String weekdayCsv = String.join(",", days.stream().map(String::valueOf).toList());
        jdbc.update("""
                INSERT INTO school_calendar_settings (id, start_date, end_date, weekdays, updated_by)
                VALUES (1, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE start_date=VALUES(start_date), end_date=VALUES(end_date),
                    weekdays=VALUES(weekdays), updated_by=VALUES(updated_by)
                """, request.startDate(), request.endDate(), weekdayCsv, actor.getName());
        recordChange(request.reason(), before.isEmpty() ? null : before, after, actor.getName());
        audit(actor.getName(), "UPDATE", "SCHOOL_CALENDAR", "schedule");
        return Map.of("saved", true, "settings", settings());
    }

    @PutMapping("/override")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> saveOverride(@Valid @RequestBody OverrideRequest request, Authentication actor) {
        Map<String, Object> settings = settings();
        requireDateInRange(request.date(), settings);
        List<Map<String, Object>> previousRows = jdbc.queryForList("""
                SELECT calendar_date AS date, am_expected AS amExpected, pm_expected AS pmExpected, reason
                FROM school_calendar_overrides WHERE calendar_date=?
                """, request.date());
        Object before = previousRows.isEmpty() ? null : previousRows.get(0);
        Map<String, Object> after = Map.of("date", request.date(), "amExpected", request.amExpected(),
                "pmExpected", request.pmExpected(), "reason", request.reason().trim());
        jdbc.update("""
                INSERT INTO school_calendar_overrides (calendar_date, am_expected, pm_expected, reason, updated_by)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE am_expected=VALUES(am_expected), pm_expected=VALUES(pm_expected),
                    reason=VALUES(reason), updated_by=VALUES(updated_by)
                """, request.date(), request.amExpected(), request.pmExpected(), request.reason().trim(), actor.getName());
        recordChange(request.reason(), Map.of("date", request.date(), "override", before == null ? "none" : before),
                Map.of("date", request.date(), "override", after), actor.getName());
        audit(actor.getName(), "UPDATE", "SCHOOL_CALENDAR_OVERRIDE", request.date().toString());
        return Map.of("saved", true, "date", request.date());
    }

    @DeleteMapping("/override")
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Map<String, Object> deleteOverride(@RequestParam LocalDate date,
            @RequestParam @NotBlank @Size(max = 500) String reason, Authentication actor) {
        if (reason == null || reason.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Give a reason for removing the date exception.");
        Map<String, Object> settings = settings();
        requireDateInRange(date, settings);
        List<Map<String, Object>> previous = jdbc.queryForList("""
                SELECT calendar_date AS date, am_expected AS amExpected, pm_expected AS pmExpected, reason
                FROM school_calendar_overrides WHERE calendar_date=?
                """, date);
        if (previous.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No date override exists.");
        jdbc.update("DELETE FROM school_calendar_overrides WHERE calendar_date=?", date);
        recordChange(reason, Map.of("date", date, "override", previous.get(0)),
                Map.of("date", date, "override", "removed; uses regular weekday schedule"), actor.getName());
        audit(actor.getName(), "DELETE", "SCHOOL_CALENDAR_OVERRIDE", date.toString());
        return Map.of("deleted", true, "date", date);
    }

    public Map<String, Object> expectedSessions(LocalDate from, LocalDate to) {
        Map<String, Object> settings = settings();
        if (settings.isEmpty() || from.isBefore((LocalDate) settings.get("startDate"))
                || to.isAfter((LocalDate) settings.get("endDate"))) return Map.of("configured", false);
        @SuppressWarnings("unchecked")
        List<Integer> weekdays = (List<Integer>) settings.get("weekdays");
        Map<LocalDate, boolean[]> overrides = new java.util.HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT calendar_date, am_expected, pm_expected FROM school_calendar_overrides
                WHERE calendar_date BETWEEN ? AND ?
                """, from, to)) {
            LocalDate date = ((java.sql.Date) row.get("calendar_date")).toLocalDate();
            overrides.put(date, new boolean[]{Boolean.TRUE.equals(row.get("am_expected")), Boolean.TRUE.equals(row.get("pm_expected"))});
        }
        long am = 0, pm = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            boolean regular = weekdays.contains(date.getDayOfWeek().getValue());
            boolean[] override = overrides.get(date);
            if (override == null) { if (regular) { am++; pm++; } }
            else { if (override[0]) am++; if (override[1]) pm++; }
        }
        return Map.of("configured", true, "expectedAmSessions", am, "expectedPmSessions", pm,
                "expectedSessions", am + pm, "startDate", settings.get("startDate"), "endDate", settings.get("endDate"));
    }

    private Map<String, Object> settings() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT start_date, end_date, weekdays, updated_by AS updatedBy, updated_at AS updatedAt
                FROM school_calendar_settings WHERE id=1
                """);
        if (rows.isEmpty()) return Map.of();
        Map<String, Object> row = rows.get(0);
        String csv = (String) row.get("weekdays");
        List<Integer> weekdays = new ArrayList<>();
        for (String value : csv.split(",")) weekdays.add(Integer.parseInt(value));
        return Map.of("startDate", ((java.sql.Date) row.get("start_date")).toLocalDate(),
                "endDate", ((java.sql.Date) row.get("end_date")).toLocalDate(), "weekdays", weekdays,
                "updatedBy", row.get("updatedBy"), "updatedAt", row.get("updatedAt"));
    }

    private static void validateRange(LocalDate start, LocalDate end) {
        if (start.isAfter(end)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The calendar start date must be on or before its end date.");
        if (ChronoUnit.DAYS.between(start, end) > 400)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Configure no more than 401 days at a time.");
    }

    private static void requireDateInRange(LocalDate date, Map<String, Object> settings) {
        if (settings.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Save the school's calendar before adding date exceptions.");
        if (date.isBefore((LocalDate) settings.get("startDate")) || date.isAfter((LocalDate) settings.get("endDate")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The date must be inside the configured school calendar.");
    }

    private void recordChange(String reason, Object before, Object after, String actor) {
        jdbc.update("""
                INSERT INTO school_calendar_changes (change_reason, previous_config, new_config, changed_by)
                VALUES (?, CAST(? AS JSON), CAST(? AS JSON), ?)
                """, reason.trim(), toJson(before), toJson(after), actor);
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not record the calendar change.", exception);
        }
    }

    private void audit(String actor, String action, String type, String id) {
        jdbc.update("""
                INSERT INTO audit_events (actor_username, action, resource_type, resource_id)
                VALUES (?, ?, ?, ?)
                """, actor, action, type, id);
    }
}
