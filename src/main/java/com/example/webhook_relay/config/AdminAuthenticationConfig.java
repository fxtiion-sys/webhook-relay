
package com.example.webhook_relay.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * Configures the administrator account for the production demo.
 */
@Configuration
@Profile("prod")
public class AdminAuthenticationConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UserDetailsService adminUserDetailsService(
            @Value("${app.security.admin-username}") String username,
            @Value("${app.security.admin-password}") String password,
            PasswordEncoder passwordEncoder
    ) {
        int passwordBytes = password.getBytes(
                java.nio.charset.StandardCharsets.UTF_8
        ).length;

        if (username.isBlank()
                || password.length() < 16
                || passwordBytes > 72) {
            throw new IllegalArgumentException(
                    "Invalid administrator credentials"
            );
        }

        var admin = User.withUsername(username)
                .password(passwordEncoder.encode(password))
                .roles("ADMIN")
                .build();

        return new InMemoryUserDetailsManager(admin);
    }
}
