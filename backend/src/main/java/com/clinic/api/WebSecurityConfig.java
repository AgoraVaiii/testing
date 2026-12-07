package com.clinic.api;

import static com.clinic.api.staff.BearerTokenFilter.PASSWORD_CHANGE_REQUIRED;
import static com.clinic.api.staff.BearerTokenFilter.STAFF_AUTHORITY;

import com.clinic.api.staff.BearerTokenFilter;
import com.clinic.api.staff.StaffAuthService;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Bearer-token authentication, role rules, and CORS for the clinic API. The frontend and API are on
 * different sites, so no cookies are used; CSRF protection is therefore off.
 */
@Configuration
public class WebSecurityConfig {
  private static final String WORKFLOW = "/api/demo/clinic-requests";

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, StaffAuthService authService)
      throws Exception {
    return http.cors(Customizer.withDefaults())
        .csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .addFilterBefore(new BearerTokenFilter(authService), AnonymousAuthenticationFilter.class)
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(
                        (request, response, e) -> {
                          Object reason =
                              request.getAttribute(BearerTokenFilter.AUTH_ERROR_ATTRIBUTE);
                          writeError(
                              response,
                              HttpServletResponse.SC_UNAUTHORIZED,
                              reason == null ? "Sign in to continue." : reason.toString());
                        })
                    .accessDeniedHandler(
                        (request, response, e) ->
                            writeError(
                                response,
                                HttpServletResponse.SC_FORBIDDEN,
                                mustChangePassword()
                                    ? "Change your temporary password before continuing."
                                    : "You do not have permission to perform this action.")))
        .authorizeHttpRequests(
            auth ->
                auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    // Public: patient booking, referral status lookup, staff sign-in.
                    .requestMatchers(HttpMethod.POST, "/api/demo/requests", "/api/demo/requests/")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/demo/requests/**")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/staff/auth/login")
                    .permitAll()
                    // Allowed even while the password must be changed.
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/staff/auth/logout",
                        "/api/staff/auth/change-password")
                    .authenticated()
                    // Role-restricted actions.
                    .requestMatchers("/api/staff/accounts", "/api/staff/accounts/**")
                    .hasRole("ADMIN")
                    .requestMatchers(
                        HttpMethod.POST,
                        WORKFLOW + "/*/accept",
                        WORKFLOW + "/*/decline",
                        WORKFLOW + "/*/cancel",
                        WORKFLOW + "/*/complete-intake")
                    .hasAnyRole("CLINICIAN", "ADMIN")
                    .requestMatchers(
                        HttpMethod.POST, WORKFLOW + "/specialist-queue/*/complete-doctor")
                    .hasRole("DOCTOR")
                    .requestMatchers(
                        HttpMethod.POST, WORKFLOW + "/specialist-queue/*/complete-dentist")
                    .hasRole("DENTIST")
                    // Any other workflow write (e.g. a new action added without a rule here) is
                    // refused.
                    .requestMatchers(HttpMethod.POST, WORKFLOW, WORKFLOW + "/**")
                    .denyAll()
                    // Everything else (state, medical records, queues, /auth/me) needs a fully
                    // signed-in staff member.
                    .anyRequest()
                    .hasAuthority(STAFF_AUTHORITY))
        .build();
  }

  @Bean
  CorsConfigurationSource corsConfigurationSource() {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOriginPatterns(
        List.of(
            "http://localhost:5173",
            "https://clinic-management-system-3cu6.vercel.app",
            "https://clinic-management-system-3cu6-*.vercel.app"));
    configuration.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
    configuration.setAllowedHeaders(List.of("Content-Type", "Authorization"));
    configuration.setMaxAge(3600L);

    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/api/**", configuration);
    return source;
  }

  private static boolean mustChangePassword() {
    Authentication auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null
        && auth.getAuthorities().stream()
            .anyMatch(a -> PASSWORD_CHANGE_REQUIRED.equals(a.getAuthority()));
  }

  private static void writeError(HttpServletResponse response, int status, String message)
      throws IOException {
    response.setStatus(status);
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    response.setCharacterEncoding(StandardCharsets.UTF_8.name());
    response
        .getWriter()
        .write("{\"error\":\"" + message.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}");
  }
}
