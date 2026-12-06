package com.schooldesk.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.session.HttpSessionEventPublisher;

@Configuration
@EnableMethodSecurity
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain schoolDeskSecurity(HttpSecurity http, SessionRegistry sessionRegistry) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/login.html", "/styles.css", "/classic.css", "/api/csrf", "/error", "/favicon.ico").permitAll()
                        .requestMatchers("/admin.html", "/api/admin/**", "/api/audit/**").hasRole("ADMIN")
                        .requestMatchers("/calendar.html").hasRole("ADMIN")
                        .requestMatchers("/finance.html", "/api/finance/**").hasAnyRole("ADMIN", "ACCOUNTANT")
                        .requestMatchers("/admissions.html").hasAnyRole("ADMIN", "REGISTRAR")
                        .requestMatchers("/attendance-england.html", "/england-attendance-report.html")
                                .hasAnyRole("ADMIN", "REGISTRAR", "VIEWER")
                        .requestMatchers("/academics.html", "/report-card.html", "/api/academics/**")
                                .hasAnyRole("ADMIN", "REGISTRAR", "TEACHER", "CLASS_MANAGER")
                        .requestMatchers("/", "/index.html", "/classes.html", "/attendance.html", "/reports.html",
                                "/api/students/**", "/api/classes/**", "/api/attendance/**", "/api/reports/**")
                                .hasAnyRole("ADMIN", "REGISTRAR", "VIEWER")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login.html")
                        .loginProcessingUrl("/login")
                        .successHandler((request, response, authentication) -> {
                            boolean passwordChangeRequired = authentication.getAuthorities().stream()
                                    .anyMatch(authority -> authority.getAuthority().equals("PWD_CHANGE_REQUIRED"));
                            boolean accountantOnly = authentication.getAuthorities().stream()
                                    .anyMatch(authority -> authority.getAuthority().equals("ROLE_ACCOUNTANT"));
                            boolean academicsOnly = authentication.getAuthorities().stream().anyMatch(authority ->
                                    authority.getAuthority().equals("ROLE_TEACHER")
                                            || authority.getAuthority().equals("ROLE_CLASS_MANAGER"));
                            String destination = passwordChangeRequired ? "/account.html?required=1"
                                    : accountantOnly ? "/finance.html"
                                    : academicsOnly ? "/academics.html" : "/";
                            response.sendRedirect(request.getContextPath() + destination);
                        })
                        .failureUrl("/login.html?error")
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login.html?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll())
                .sessionManagement(session -> session
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry));
        http.addFilterBefore(new PasswordChangeRequiredFilter(), AuthorizationFilter.class);
        // Spring Security's session-backed CSRF protection remains enabled.
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SessionRegistry sessionRegistry() { return new SessionRegistryImpl(); }

    @Bean
    HttpSessionEventPublisher httpSessionEventPublisher() { return new HttpSessionEventPublisher(); }
}
