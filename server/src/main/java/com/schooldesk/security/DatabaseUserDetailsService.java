package com.schooldesk.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final JdbcTemplate jdbc;

    public DatabaseUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        try {
            return jdbc.queryForObject(
                    "SELECT username, password_hash, role, enabled, must_change_password FROM app_users WHERE username = ?",
                    (rs, row) -> {
                        List<GrantedAuthority> authorities = new ArrayList<>();
                        authorities.add(new SimpleGrantedAuthority("ROLE_" + rs.getString("role")));
                        if (rs.getBoolean("must_change_password")) {
                            authorities.add(new SimpleGrantedAuthority("PWD_CHANGE_REQUIRED"));
                        }
                        return User.withUsername(rs.getString("username"))
                                .password(rs.getString("password_hash"))
                                .authorities(authorities)
                                .disabled(!rs.getBoolean("enabled"))
                                .build();
                    },
                    username.trim().toLowerCase());
        } catch (EmptyResultDataAccessException exception) {
            throw new UsernameNotFoundException("Invalid username or password.");
        }
    }
}
