package com.clinic.api.staff;

import com.clinic.api.repository.ClinicRepository;
import com.clinic.api.service.ServiceResult;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Staff sign-in, bearer-token sessions, and self-service password changes. */
@Service
public class StaffAuthService {
  static final Duration SESSION_TTL = Duration.ofHours(12);
  static final String GENERIC_LOGIN_ERROR = "Incorrect username or password.";
  static final String LOCKED_ERROR = "Too many failed sign-in attempts. Try again in 15 minutes.";

  private final ClinicRepository repository;
  private final PasswordEncoder passwordEncoder;
  private final LoginAttemptLimiter limiter;
  private final StaffAudit audit;

  /** Compared against when the username is unknown, so both failure paths cost one BCrypt check. */
  private final String dummyHash;

  public StaffAuthService(
      ClinicRepository repository,
      PasswordEncoder passwordEncoder,
      LoginAttemptLimiter limiter,
      StaffAudit audit) {
    this.repository = repository;
    this.passwordEncoder = passwordEncoder;
    this.limiter = limiter;
    this.audit = audit;
    this.dummyHash = passwordEncoder.encode(StaffSecrets.newToken());
  }

  public ServiceResult<Map<String, Object>> login(String rawUsername, String rawPassword) {
    String username = normalizeUsername(rawUsername);
    String password = rawPassword == null ? "" : rawPassword;
    if (username.isEmpty() || password.isEmpty())
      return error(400, "Enter your username and password.");
    if (limiter.isLocked(username)) return error(429, LOCKED_ERROR);

    Optional<UserRow> user = findActiveUser(username);
    boolean valid =
        StaffSecrets.fitsBcrypt(password)
            && passwordEncoder.matches(password, user.map(UserRow::passwordHash).orElse(dummyHash))
            && user.isPresent();
    if (!valid) {
      limiter.recordFailure(username);
      return error(401, GENERIC_LOGIN_ERROR);
    }
    limiter.reset(username);

    UserRow account = user.get();
    String token = StaffSecrets.newToken();
    Instant expiresAt = Instant.now().plus(SESSION_TTL).truncatedTo(ChronoUnit.SECONDS);
    repository.update(
        "DELETE FROM staff_sessions WHERE expires_at < ?",
        Timestamp.from(Instant.now().minus(Duration.ofDays(7))));
    repository.update(
        "INSERT INTO staff_sessions(staff_user_id, token_hash, expires_at) VALUES (?, ?, ?)",
        account.id(),
        StaffSecrets.hashToken(token),
        Timestamp.from(expiresAt));

    Map<String, Object> body = new LinkedHashMap<>();
    body.put("token", token);
    body.put("expiresAt", expiresAt.toString());
    body.put(
        "user",
        StaffPrincipal.userView(
            account.username(),
            account.displayName(),
            account.role(),
            account.mustChangePassword()));
    return ServiceResult.ok(body);
  }

  /** Resolves a bearer token to an active, unexpired, unrevoked session of an active user. */
  public Optional<StaffPrincipal> resolve(String token) {
    List<StaffPrincipal> rows =
        repository.query(
            """
            SELECT s.id session_id, u.id, u.username, u.display_name, u.role, u.must_change_password
            FROM staff_sessions s JOIN staff_users u ON u.id = s.staff_user_id
            WHERE s.token_hash = ? AND s.revoked_at IS NULL AND s.expires_at > now() AND u.active
            """,
            (rs, row) ->
                new StaffPrincipal(
                    rs.getObject("id", UUID.class),
                    rs.getObject("session_id", UUID.class),
                    rs.getString("username"),
                    rs.getString("display_name"),
                    rs.getString("role"),
                    rs.getBoolean("must_change_password")),
            StaffSecrets.hashToken(token));
    return rows.stream().findFirst();
  }

  public void logout(StaffPrincipal principal) {
    repository.update(
        "UPDATE staff_sessions SET revoked_at = now() WHERE id = ? AND revoked_at IS NULL",
        principal.sessionId());
  }

  @Transactional
  public ServiceResult<Map<String, Object>> changePassword(
      StaffPrincipal principal, String currentPassword, String newPassword) {
    String current = currentPassword == null ? "" : currentPassword;
    String next = newPassword == null ? "" : newPassword;
    if (current.isEmpty()) return error(400, "Enter your current password.");
    String hash =
        repository.queryForObject(
            "SELECT password_hash FROM staff_users WHERE id = ? FOR UPDATE",
            String.class,
            principal.id());
    if (!StaffSecrets.fitsBcrypt(current) || !passwordEncoder.matches(current, hash))
      return error(400, "Current password is incorrect.");
    String invalid = validateNewPassword(next);
    if (invalid != null) return error(400, invalid);
    if (next.equals(current))
      return error(400, "Choose a password that is different from your current password.");

    repository.update(
        "UPDATE staff_users SET password_hash = ?, must_change_password = FALSE, updated_at = now() WHERE id = ?",
        passwordEncoder.encode(next),
        principal.id());
    repository.update(
        "UPDATE staff_sessions SET revoked_at = now() WHERE staff_user_id = ? AND id <> ? AND revoked_at IS NULL",
        principal.id(),
        principal.sessionId());
    audit.record(
        principal.id(),
        "STAFF_PASSWORD_CHANGED",
        principal.id(),
        "Password changed by " + principal.username());

    return ServiceResult.ok(
        Map.of(
            "user",
            StaffPrincipal.userView(
                principal.username(), principal.displayName(), principal.role(), false)));
  }

  static String validateNewPassword(String password) {
    if (password.length() < StaffSecrets.MIN_PASSWORD_LENGTH)
      return "Use at least " + StaffSecrets.MIN_PASSWORD_LENGTH + " characters.";
    if (!StaffSecrets.fitsBcrypt(password))
      return "Use at most " + StaffSecrets.MAX_PASSWORD_BYTES + " bytes.";
    return null;
  }

  static String normalizeUsername(String username) {
    return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
  }

  static ServiceResult<Map<String, Object>> error(int status, String message) {
    return new ServiceResult<>(status, Map.of("error", message));
  }

  private Optional<UserRow> findActiveUser(String username) {
    return repository
        .query(
            """
            SELECT id, username, display_name, password_hash, role, must_change_password
            FROM staff_users WHERE lower(username) = ? AND active
            """,
            (rs, row) ->
                new UserRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("username"),
                    rs.getString("display_name"),
                    rs.getString("password_hash"),
                    rs.getString("role"),
                    rs.getBoolean("must_change_password")),
            username)
        .stream()
        .findFirst();
  }

  private record UserRow(
      UUID id,
      String username,
      String displayName,
      String passwordHash,
      String role,
      boolean mustChangePassword) {}
}
