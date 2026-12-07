package com.clinic.api;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/** CORS settings for the clinic frontend and API. */
@Configuration
public class WebSecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/demo/requests", "/api/demo/clinic-requests/**"))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/demo/state").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/demo/medical-records").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/demo/requests", "/api/demo/requests/").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/demo/requests/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/demo/clinic-requests/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/demo/clinic-requests/**").permitAll()
                .anyRequest().authenticated()
            )
            .httpBasic(Customizer.withDefaults())
            .build();
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of(
            "http://localhost:5173",
            "https://clinic-management-system-3cu6.vercel.app",
            "https://clinic-management-system-3cu6-*.vercel.app"
        ));
        configuration.setAllowedMethods(List.of("GET", "POST", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/demo/**", configuration);
        return source;
    }
}
