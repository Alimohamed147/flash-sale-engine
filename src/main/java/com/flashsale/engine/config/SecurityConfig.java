package com.flashsale.engine.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration.
 *
 * <h3>Role model</h3>
 * <ul>
 *   <li>{@code ADMIN} — full access including sale creation and audit reports</li>
 *   <li>{@code CUSTOMER} — can browse sales and submit purchases</li>
 * </ul>
 *
 * <p>The application uses stateless HTTP Basic auth for simplicity.
 * A production deployment would swap this for JWT / OAuth2.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())   // disabled for REST API; CSRF tokens for browser UIs only
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Public read-only endpoints
                .requestMatchers(HttpMethod.GET, "/api/v1/sales/**").permitAll()
                .requestMatchers("/actuator/health").permitAll()
                // Admin-only paths enforced both here and at method level (@PreAuthorize)
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                // All other endpoints require authentication
                .anyRequest().authenticated()
            )
            .httpBasic(org.springframework.security.config.Customizer.withDefaults());

        return http.build();
    }

    @Bean
    public UserDetailsService userDetailsService(PasswordEncoder encoder) {
        // In-memory users — replace with a database-backed UserDetailsService in production
        return new InMemoryUserDetailsManager(
            User.builder()
                .username("admin")
                .password(encoder.encode("admin-secret"))
                .roles("ADMIN", "CUSTOMER")
                .build(),
            User.builder()
                .username("customer1")
                .password(encoder.encode("pass123"))
                .roles("CUSTOMER")
                .build()
        );
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
