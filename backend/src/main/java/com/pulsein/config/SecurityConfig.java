package com.pulsein.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pulsein.auth.JwtAuthFilter;
import com.pulsein.auth.JwtProvider;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final ObjectMapper objectMapper;
    private final boolean loadtest;

    public SecurityConfig(ObjectMapper objectMapper, @Value("${app.loadtest.enabled}") boolean loadtest) {
        this.objectMapper = objectMapper;
        this.loadtest = loadtest;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtProvider jwtProvider) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    if (loadtest) {
                        auth.requestMatchers("/api/loadtest/**").permitAll();
                    }
                    auth
                            .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/signup").permitAll()
                            .requestMatchers("/ws", "/ws/**", "/error").permitAll()
                            .requestMatchers("/actuator/health", "/actuator/prometheus").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/check-in").hasRole("STUDENT")
                            .requestMatchers(HttpMethod.POST, "/api/sessions/*/manual-requests").hasRole("STUDENT")
                            .requestMatchers("/api/enrollments", "/api/enrollments/**").hasRole("STUDENT")
                            .requestMatchers("/api/me/**").authenticated()
                            .requestMatchers("/api/admin/**").hasRole("ADMIN")
                            .requestMatchers("/api/**").hasRole("PROFESSOR")
                            .anyRequest().denyAll();
                })
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> write(res, 401, "로그인이 필요해요"))
                        .accessDeniedHandler((req, res, ex) -> write(res, 403, "권한이 없어요")))
                .addFilterBefore(new JwtAuthFilter(jwtProvider), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private void write(HttpServletResponse res, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(res.getWriter(), Map.of("message", message));
    }
}
