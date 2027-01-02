package com.dropzone.security;

import com.dropzone.session.service.SessionService;
import com.dropzone.session.service.SessionTokens;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

@Configuration(proxyBeanMethods = false)
public class RoomApiSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain roomApi(HttpSecurity http, SessionService sessions, SessionTokens tokens,
                                RequestLimits limits, ObjectMapper mapper,
                                @Value("${dropzone.origin}") String origin) throws Exception {
        if (origin.isBlank() || origin.equals("null") || origin.equals("*")) {
            throw new IllegalArgumentException("An exact DropZone origin is required");
        }
        // This chain replaces servlet-session CSRF with a header bound to the opaque cookie.
        http.securityMatcher("/ws", "/api/v1/session", "/api/v1/rooms", "/api/v1/rooms/**")
                .sessionManagement(config -> config.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(config -> config.disable())
                .requestCache(config -> config.disable())
                .addFilterBefore(new SessionFilter(sessions, tokens, limits, mapper, origin),
                        AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, "/api/v1/session").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }
}
