package com.schooldesk.security;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CsrfController {
    @GetMapping("/api/csrf")
    CsrfToken csrfToken(CsrfToken csrfToken) {
        return csrfToken;
    }
}
