package com.schooldesk.security;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SessionController {
    private final String schoolName;
    private final String currencyCode;

    public SessionController(@Value("${schooldesk.school-name:Sample School}") String schoolName,
            @Value("${schooldesk.currency:GBP}") String currencyCode) {
        this.schoolName = schoolName;
        try {
            this.currencyCode = java.util.Currency.getInstance(currencyCode.trim().toUpperCase()).getCurrencyCode();
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("schooldesk.currency must be a valid ISO 4217 currency code, such as GBP.", exception);
        }
    }

    @GetMapping("/api/me")
    CurrentUser currentUser(Authentication authentication) {
        List<String> roles = authentication.getAuthorities().stream()
                .filter(authority -> authority.getAuthority().startsWith("ROLE_"))
                .map(authority -> authority.getAuthority().replaceFirst("^ROLE_", ""))
                .toList();
        boolean mustChangePassword = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("PWD_CHANGE_REQUIRED"));
        return new CurrentUser(authentication.getName(), roles, schoolName, currencyCode, mustChangePassword);
    }

    record CurrentUser(String username, List<String> roles, String schoolName, String currencyCode, boolean mustChangePassword) { }
}
