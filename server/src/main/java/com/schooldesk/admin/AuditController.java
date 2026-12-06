package com.schooldesk.admin;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {
    private final JdbcTemplate jdbc;
    public AuditController(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @GetMapping
    public List<Map<String, Object>> recent(@RequestParam(defaultValue="100") int limit) {
        return jdbc.queryForList("SELECT id, actor_username AS actor, action, resource_type AS resourceType, resource_id AS resourceId, occurred_at AS occurredAt FROM audit_events ORDER BY occurred_at DESC, id DESC LIMIT ?",
                Math.max(1, Math.min(limit, 200)));
    }
}
