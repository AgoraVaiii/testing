package com.clinic.api.staff;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The signed-in staff member resolved from a bearer token. Never carries a password or hash. */
public record StaffPrincipal(UUID id, UUID sessionId, String username, String displayName, String role,
                             boolean mustChangePassword) {

    /** Public user shape returned by login and /auth/me. */
    public Map<String, Object> toUserView() {
        return userView(username, displayName, role, mustChangePassword);
    }

    static Map<String, Object> userView(String username, String displayName, String role, boolean mustChangePassword) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("username", username);
        user.put("displayName", displayName);
        user.put("role", role);
        user.put("mustChangePassword", mustChangePassword);
        return user;
    }
}
