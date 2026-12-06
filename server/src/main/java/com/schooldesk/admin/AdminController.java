package com.schooldesk.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final SessionRegistry sessionRegistry;

    public AdminController(JdbcTemplate jdbc, PasswordEncoder encoder, SessionRegistry sessionRegistry) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.sessionRegistry = sessionRegistry;
    }

    public record StaffRequest(@NotBlank @Size(max=80) String username,
                               @NotBlank @Size(max=120) String displayName,
                               @NotBlank @Size(min=14, max=200) String password,
                               @NotBlank String role,
                               @Size(max=40) String employeeCode,
                               @Size(max=30) String telephone,
                               @Size(max=100) String jobTitle) {}
    public record StaffUpdate(@NotBlank @Size(max=120) String displayName,
                              @NotBlank String role,
                              boolean enabled,
                              @Size(max=40) String employeeCode,
                              @Size(max=30) String telephone,
                              @Size(max=100) String jobTitle) {}
    public record PasswordReset(@NotBlank @Size(min=14, max=200) String password) {}

    @GetMapping("/staff")
    public List<Map<String, Object>> staff() {
        return jdbc.queryForList("SELECT id, username, display_name AS displayName, role, enabled, must_change_password AS mustChangePassword, employee_code AS employeeCode, telephone, job_title AS jobTitle, created_at AS createdAt FROM app_users ORDER BY display_name");
    }

    @PostMapping("/staff")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createStaff(@Valid @RequestBody StaffRequest request, Authentication actor) {
        String username = request.username().trim().toLowerCase();
        String role = request.role().trim().toUpperCase();
        if (!List.of("ADMIN", "REGISTRAR", "VIEWER", "ACCOUNTANT", "TEACHER", "CLASS_MANAGER").contains(role))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid SchoolDesk staff role.");
        try {
            jdbc.update("INSERT INTO app_users (username, display_name, password_hash, role, enabled, must_change_password, employee_code, telephone, job_title) VALUES (?, ?, ?, ?, TRUE, TRUE, ?, ?, ?)",
                    username, request.displayName().trim(), encoder.encode(request.password()), role,
                    clean(request.employeeCode()), clean(request.telephone()), clean(request.jobTitle()));
        } catch (DuplicateKeyException ex) {
            Integer usernameTaken = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE username=?", Integer.class, username);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    usernameTaken != null && usernameTaken > 0 ? "That username is already in use." : "That employee code is already in use.");
        }
        jdbc.update("INSERT INTO audit_events (actor_username, action, resource_type, resource_id) VALUES (?, 'CREATE', 'STAFF', ?)",
                actor.getName(), username);
        return jdbc.queryForMap("SELECT id, username, display_name AS displayName, role, enabled, employee_code AS employeeCode, telephone, job_title AS jobTitle, created_at AS createdAt FROM app_users WHERE username = ?", username);
    }

    @PostMapping("/staff/{id}/reset-password")
    @Transactional
    public Map<String, Object> resetPassword(@PathVariable long id, @Valid @RequestBody PasswordReset request, Authentication actor) {
        String username;
        try {
            username = jdbc.queryForObject("SELECT username FROM app_users WHERE id=? FOR UPDATE", String.class, id);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Staff account not found.");
        }
        jdbc.update("UPDATE app_users SET password_hash=?, must_change_password=TRUE WHERE id=?",
                encoder.encode(request.password()), id);
        jdbc.update("INSERT INTO audit_events (actor_username, action, resource_type, resource_id) VALUES (?, 'RESET_PASSWORD', 'STAFF', ?)",
                actor.getName(), username);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                expireSessions(username);
            }
        });
        return Map.of("message", "Temporary password set. The staff member must change it at their next sign-in.",
                "sessionsSignedOut", true);
    }

    @PatchMapping("/staff/{id}")
    @Transactional
    public Map<String, Object> updateStaff(@PathVariable long id, @Valid @RequestBody StaffUpdate request, Authentication actor) {
        String role = request.role().trim().toUpperCase();
        if (!List.of("ADMIN", "REGISTRAR", "VIEWER", "ACCOUNTANT", "TEACHER", "CLASS_MANAGER").contains(role))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid SchoolDesk staff role.");
        Map<String, Object> target;
        try {
            target = jdbc.queryForMap("SELECT username, role, enabled FROM app_users WHERE id = ? FOR UPDATE", id);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Staff account not found.");
        }
        String targetUsername = String.valueOf(target.get("username"));
        String targetRole = String.valueOf(target.get("role"));
        boolean targetEnabled = Boolean.TRUE.equals(target.get("enabled"));
        boolean accessChanged = !targetRole.equals(role) || targetEnabled != request.enabled();
        boolean remainsAdmin = request.enabled() && role.equals("ADMIN");
        if (targetUsername.equals(actor.getName()) && !remainsAdmin)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot disable or demote your own administrator account.");
        if (targetRole.equals("ADMIN") && targetEnabled && !remainsAdmin) {
            Integer otherAdmins = jdbc.queryForObject("SELECT COUNT(*) FROM app_users WHERE role='ADMIN' AND enabled=TRUE AND id<>?", Integer.class, id);
            if (otherAdmins != null && otherAdmins == 0)
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Keep at least one enabled administrator account.");
        }
        try {
            jdbc.update("UPDATE app_users SET display_name=?, role=?, enabled=?, employee_code=?, telephone=?, job_title=? WHERE id=?",
                    request.displayName().trim(), role, request.enabled(), clean(request.employeeCode()),
                    clean(request.telephone()), clean(request.jobTitle()), id);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That employee code is already in use.");
        }
        jdbc.update("INSERT INTO audit_events (actor_username, action, resource_type, resource_id) VALUES (?, 'UPDATE', 'STAFF', ?)",
                actor.getName(), targetUsername);
        if (accessChanged) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    expireSessions(targetUsername);
                }
            });
        }
        Map<String, Object> updated = new LinkedHashMap<>(jdbc.queryForMap(
                "SELECT id, username, display_name AS displayName, role, enabled, employee_code AS employeeCode, telephone, job_title AS jobTitle, created_at AS createdAt FROM app_users WHERE id=?", id));
        updated.put("sessionsSignedOut", accessChanged);
        return updated;
    }

    private void expireSessions(String username) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            boolean matches = principal instanceof UserDetails details
                    ? username.equals(details.getUsername())
                    : username.equals(principal);
            if (!matches) continue;
            for (SessionInformation session : sessionRegistry.getAllSessions(principal, false)) {
                session.expireNow();
            }
        }
    }

    private String clean(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
