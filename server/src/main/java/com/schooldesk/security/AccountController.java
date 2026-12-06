package com.schooldesk.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/me")
@PreAuthorize("isAuthenticated()")
public class AccountController {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;

    public AccountController(JdbcTemplate jdbc, PasswordEncoder passwordEncoder, SessionRegistry sessionRegistry) {
        this.jdbc=jdbc;
        this.passwordEncoder=passwordEncoder;
        this.sessionRegistry=sessionRegistry;
    }

    public record PasswordChange(@NotBlank @Size(max=200) String currentPassword,
            @NotBlank @Size(min=14,max=200) String newPassword) { }

    @PostMapping("/password")
    @Transactional
    public Map<String,String> changePassword(@Valid @RequestBody PasswordChange request,
            Authentication authentication,HttpServletRequest servletRequest) {
        String username=authentication.getName();
        String savedHash;
        try { savedHash=jdbc.queryForObject("SELECT password_hash FROM app_users WHERE username=? AND enabled=TRUE",String.class,username); }
        catch(org.springframework.dao.EmptyResultDataAccessException exception){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Account is unavailable.");}
        if(!passwordEncoder.matches(request.currentPassword(),savedHash))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Current password is incorrect.");
        if(passwordEncoder.matches(request.newPassword(),savedHash))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a new password different from the current one.");
        jdbc.update("UPDATE app_users SET password_hash=?, must_change_password=FALSE WHERE username=?",
                passwordEncoder.encode(request.newPassword()), username);
        jdbc.update("INSERT INTO audit_events (actor_username,action,resource_type,resource_id) VALUES (?, 'PASSWORD_CHANGE', 'STAFF', ?)",username,username);
        String currentSessionId = servletRequest.getSession(false) == null ? null : servletRequest.getSession(false).getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (SessionInformation session : sessionRegistry.getAllSessions(authentication.getPrincipal(), false)) {
                    if (!session.getSessionId().equals(currentSessionId)) session.expireNow();
                }
                Authentication current = SecurityContextHolder.getContext().getAuthentication();
                if (current != null && current.getName().equals(username)) {
                    List<? extends GrantedAuthority> refreshedAuthorities = current.getAuthorities().stream()
                            .filter(authority -> !authority.getAuthority().equals("PWD_CHANGE_REQUIRED"))
                            .toList();
                    UsernamePasswordAuthenticationToken refreshed = new UsernamePasswordAuthenticationToken(
                            current.getPrincipal(), null, refreshedAuthorities);
                    refreshed.setDetails(current.getDetails());
                    SecurityContextHolder.getContext().setAuthentication(refreshed);
                }
            }
        });
        return Map.of("message", "Password changed. Other signed-in sessions have been signed out.");
    }
}
