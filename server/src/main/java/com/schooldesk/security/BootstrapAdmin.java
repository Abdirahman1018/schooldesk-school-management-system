package com.schooldesk.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BootstrapAdmin implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String password;
    private final String displayName;

    public BootstrapAdmin(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${schooldesk.bootstrap.admin-username:}") String username,
            @Value("${schooldesk.bootstrap.admin-password:}") String password,
            @Value("${schooldesk.bootstrap.admin-display-name}") String displayName) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.username = username;
        this.password = password;
        this.displayName = displayName;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long users = jdbc.queryForObject("SELECT COUNT(*) FROM app_users", Long.class);
        if (users != null && users > 0) {
            return;
        }
        String normalizedUsername = username.trim().toLowerCase();
        if (normalizedUsername.isBlank() || password.isBlank()) {
            throw new IllegalStateException(
                    "First startup needs SCHOOLDESK_ADMIN_USER and SCHOOLDESK_ADMIN_PASSWORD environment variables.");
        }
        if (normalizedUsername.length() > 80 || password.length() < 14 || displayName.isBlank()) {
            throw new IllegalStateException(
                    "Bootstrap admin needs a username up to 80 characters, a password of at least 14 characters, and a display name.");
        }
        jdbc.update(
                "INSERT INTO app_users (username, display_name, password_hash, role, enabled, must_change_password) VALUES (?, ?, ?, 'ADMIN', TRUE, TRUE)",
                normalizedUsername,
                displayName.trim(),
                passwordEncoder.encode(password));
        System.out.println("SchoolDesk administrator account created from environment settings.");
    }
}
