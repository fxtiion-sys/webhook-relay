package com.example.webhook_relay.config;

import com.example.webhook_relay.ratelimit.IncomingRateLimiter;
import com.example.webhook_relay.security.AdminApiKeyFilter;
import com.example.webhook_relay.security.IncomingRateLimitFilter;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import com.example.webhook_relay.security.IncomingRateLimitFilter.Scope;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    @Profile("prod")
    IncomingRateLimiter incomingRateLimiter() {
        return new IncomingRateLimiter();
    }

    @Bean
    @Profile("prod")
    @Order(1)
    SecurityFilterChain productionApiSecurity(
            HttpSecurity http,
            @Value("${app.security.admin-api-key}") String apiKey,
            IncomingRateLimiter rateLimiter
    ) throws Exception {

        http
                .securityMatcher(
                        "/endpoints",
                        "/endpoints/**",
                        "/events",
                        "/deliveries",
                        "/deliveries/**"
                )
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(
                                (request, response, exception) ->
                                        response.sendError(
                                                401,
                                                "Authentication required"
                                        )
                        )
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                HttpMethod.GET,
                                "/endpoints/**",
                                "/deliveries",
                                "/deliveries/**"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/endpoints",
                                "/events",
                                "/deliveries/*/replay"
                        ).hasRole("API_ADMIN")
                        .anyRequest().denyAll()
                )
                .addFilterBefore(
                        new AdminApiKeyFilter(apiKey),
                        AnonymousAuthenticationFilter.class
                )
                .addFilterAfter(
                        new IncomingRateLimitFilter(
                                rateLimiter,
                                Scope.NON_LOGIN
                        ),
                        AuthorizationFilter.class
                );

        return http.build();
    }

    @Bean
    @Profile("prod")
    @Order(2)
    SecurityFilterChain productionWebSecurity(
            HttpSecurity http,
            IncomingRateLimiter rateLimiter
    ) throws Exception {

        http
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(form -> form
                        .defaultSuccessUrl(
                                "/ui/deliveries",
                                true
                        )
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutSuccessUrl("/ui/deliveries")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("SESSION", "JSESSIONID")
                        .permitAll()
                )
                .sessionManagement(session -> session
                        .sessionCreationPolicy(
                                SessionCreationPolicy.IF_REQUIRED
                        )
                )
                .csrf(csrf -> csrf
                        .ignoringRequestMatchers("/mock-receiver")
                )
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(
                                DispatcherType.ERROR
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/ui/deliveries",
                                "/ui/deliveries/**",
                                "/swagger-ui.html",
                                "/swagger-ui/**",
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/css/**",
                                "/actuator/health",
                                "/actuator/prometheus"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/mock-receiver"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/ui/deliveries/*/replay"
                        ).hasRole("ADMIN")
                        .anyRequest().denyAll()
                )
                .addFilterBefore(
                        new IncomingRateLimitFilter(
                                rateLimiter,
                                Scope.LOGIN_ONLY
                        ),
                        UsernamePasswordAuthenticationFilter.class
                )
                .addFilterAfter(
                        new IncomingRateLimitFilter(
                                rateLimiter,
                                Scope.NON_LOGIN
                        ),
                        AuthorizationFilter.class
                );

        return http.build();
    }

    @Bean
    @Profile("!prod")
    SecurityFilterChain developmentSecurity(
            HttpSecurity http
    ) throws Exception {

        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().permitAll()
                );

        return http.build();
    }
}