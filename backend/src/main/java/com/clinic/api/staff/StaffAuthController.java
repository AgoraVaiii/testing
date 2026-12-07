package com.clinic.api.staff;

import com.clinic.api.service.ServiceResult;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Staff sign-in endpoints. Authorization rules live in WebSecurityConfig. */
@RestController
@RequestMapping("/api/staff/auth")
public class StaffAuthController {
    private final StaffAuthService service;

    public StaffAuthController(StaffAuthService service) { this.service = service; }

    public record LoginRequest(String username, String password) {}
    public record ChangePasswordRequest(String currentPassword, String newPassword) {}

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody(required = false) LoginRequest body) {
        LoginRequest input = body == null ? new LoginRequest(null, null) : body;
        return toResponse(service.login(input.username(), input.password()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal StaffPrincipal principal) {
        service.logout(principal);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal StaffPrincipal principal) {
        return principal.toUserView();
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(@AuthenticationPrincipal StaffPrincipal principal,
                                            @RequestBody(required = false) ChangePasswordRequest body) {
        ChangePasswordRequest input = body == null ? new ChangePasswordRequest(null, null) : body;
        return toResponse(service.changePassword(principal, input.currentPassword(), input.newPassword()));
    }

    static ResponseEntity<?> toResponse(ServiceResult<?> result) {
        return ResponseEntity.status(result.status()).body(result.body());
    }
}
