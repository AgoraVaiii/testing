package com.clinic.api.staff;

import static com.clinic.api.staff.StaffAuthController.toResponse;

import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Administrator staff-account management. Restricted to ADMIN in WebSecurityConfig. */
@RestController
@RequestMapping("/api/staff/accounts")
public class StaffAccountController {
    private final StaffAccountService service;

    public StaffAccountController(StaffAccountService service) { this.service = service; }

    public record CreateAccountRequest(String displayName, String username, String role) {}

    @GetMapping
    public List<Map<String, Object>> list() { return service.list(); }

    @PostMapping
    public ResponseEntity<?> create(@AuthenticationPrincipal StaffPrincipal actor,
                                    @RequestBody(required = false) CreateAccountRequest body) {
        CreateAccountRequest input = body == null ? new CreateAccountRequest(null, null, null) : body;
        return toResponse(service.create(actor, input.displayName(), input.username(), input.role()));
    }

    @PostMapping("/{username}/reset-password")
    public ResponseEntity<?> resetPassword(@AuthenticationPrincipal StaffPrincipal actor, @PathVariable String username) {
        return toResponse(service.resetPassword(actor, username));
    }

    @DeleteMapping("/{username}")
    public ResponseEntity<?> deactivate(@AuthenticationPrincipal StaffPrincipal actor, @PathVariable String username) {
        return toResponse(service.deactivate(actor, username));
    }
}
