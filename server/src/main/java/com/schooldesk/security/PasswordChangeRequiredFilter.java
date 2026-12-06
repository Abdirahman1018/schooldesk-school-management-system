package com.schooldesk.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

final class PasswordChangeRequiredFilter extends OncePerRequestFilter {
    private static final Set<String> ALLOWED_PATHS = Set.of(
            "/account.html", "/account.js", "/styles.css", "/api/csrf", "/api/me",
            "/api/me/password", "/login.html", "/login", "/logout", "/error", "/favicon.ico");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean passwordChangeRequired = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                        .anyMatch(authority -> authority.getAuthority().equals("PWD_CHANGE_REQUIRED"));
        if (!passwordChangeRequired) {
            chain.doFilter(request, response);
            return;
        }

        String path = request.getServletPath();
        if (ALLOWED_PATHS.contains(path)) {
            chain.doFilter(request, response);
            return;
        }
        if ("GET".equals(request.getMethod()) && ("/".equals(path) || path.endsWith(".html"))) {
            response.sendRedirect(request.getContextPath() + "/account.html?required=1");
            return;
        }
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Change your temporary password before continuing.");
    }
}
