package com.clinic.api.staff;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Resolves "Authorization: Bearer &lt;token&gt;" to a staff user. Expired, revoked, or unknown tokens and
 * inactive users stay anonymous, so protected endpoints answer 401 through the entry point.
 *
 * <p>Not a Spring bean on purpose: as a bean, Spring Boot would also register it as a plain servlet filter.
 */
public class BearerTokenFilter extends OncePerRequestFilter {
    /** Granted to every signed-in staff member who does not need to change their password. */
    public static final String STAFF_AUTHORITY = "STAFF";
    /** The only authority granted while must_change_password is true. */
    public static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";
    /** Request attribute holding why a presented token was rejected; read by the 401 entry point. */
    public static final String AUTH_ERROR_ATTRIBUTE = BearerTokenFilter.class.getName() + ".error";

    private final StaffAuthService authService;
    private final SecurityContextHolderStrategy contextHolder = SecurityContextHolder.getContextHolderStrategy();

    public BearerTokenFilter(StaffAuthService authService) { this.authService = authService; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            String token = header.substring(7).trim();
            Optional<StaffPrincipal> principal = token.isEmpty() ? Optional.empty() : authService.resolve(token);
            if (principal.isPresent()) {
                SecurityContext context = contextHolder.createEmptyContext();
                context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    principal.get(), null, authorities(principal.get())));
                contextHolder.setContext(context);
            } else {
                request.setAttribute(AUTH_ERROR_ATTRIBUTE, "Your session expired. Please sign in again.");
            }
        }
        chain.doFilter(request, response);
    }

    static List<GrantedAuthority> authorities(StaffPrincipal principal) {
        if (principal.mustChangePassword()) return List.of(new SimpleGrantedAuthority(PASSWORD_CHANGE_REQUIRED));
        return List.of(new SimpleGrantedAuthority("ROLE_" + principal.role()), new SimpleGrantedAuthority(STAFF_AUTHORITY));
    }
}
