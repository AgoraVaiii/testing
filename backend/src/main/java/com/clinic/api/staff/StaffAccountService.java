package com.clinic.api.staff;

import static com.clinic.api.staff.StaffAuthService.error;
import static com.clinic.api.staff.StaffAuthService.normalizeUsername;

import com.clinic.api.repository.ClinicRepository;
import com.clinic.api.service.ServiceResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/** Administrator operations on staff accounts. Password hashes never leave this class. */
@Service
public class StaffAccountService {
  static final Pattern USERNAME = Pattern.compile("^[a-z0-9_.-]{3,40}$");
  private static final Set<String> CREATABLE_ROLES = Set.of("CLINICIAN", "DOCTOR", "DENTIST");
  private static final String ACCOUNT_COLUMNS =
      "id, username, display_name, role, active, must_change_password, created_at";
  private static final RowMapper<Account> ACCOUNT_MAPPER =
      (rs, row) ->
          new Account(
              rs.getObject("id", UUID.class),
              rs.getString("username"),
              rs.getString("display_name"),
              rs.getString("role"),
              rs.getBoolean("active"),
              rs.getBoolean("must_change_password"),
              rs.getTimestamp("created_at").toInstant().toString());

  private final ClinicRepository repository;
  private final PasswordEncoder passwordEncoder;
  private final StaffAudit audit;

  public StaffAccountService(
      ClinicRepository repository, PasswordEncoder passwordEncoder, StaffAudit audit) {
    this.repository = repository;
    this.passwordEncoder = passwordEncoder;
    this.audit = audit;
  }

  public List<Map<String, Object>> list() {
    return repository
        .query(
            "SELECT "
                + ACCOUNT_COLUMNS
                + " FROM staff_users ORDER BY active DESC, created_at, username",
            ACCOUNT_MAPPER)
        .stream()
        .map(Account::toView)
        .toList();
  }

  @Transactional
  public ServiceResult<Map<String, Object>> create(
      StaffPrincipal actor, String rawDisplayName, String rawUsername, String rawRole) {
    String displayName = rawDisplayName == null ? "" : rawDisplayName.trim();
    String username = normalizeUsername(rawUsername);
    String role = rawRole == null ? "" : rawRole.trim().toUpperCase(Locale.ROOT);
    if (displayName.isEmpty() || displayName.length() > 120)
      return error(400, "Enter a full name of up to 120 characters.");
    if (!USERNAME.matcher(username).matches())
      return error(
          400, "Usernames are 3 to 40 characters: letters, numbers, dots, dashes, or underscores.");
    if (!CREATABLE_ROLES.contains(role))
      return error(400, "Select a valid staff role: clinician, doctor, or dentist.");
    if (usernameTaken(username)) return error(409, "This username is already in use.");

    UUID id;
    try {
      id =
          repository.queryForObject(
              """
                INSERT INTO staff_users(username, display_name, password_hash, role, active, must_change_password)
                VALUES (?, ?, ?, ?, TRUE, TRUE) RETURNING id
                """,
              UUID.class,
              username,
              displayName,
              passwordEncoder.encode(StaffSecrets.DEFAULT_STAFF_PASSWORD),
              role);
    } catch (DuplicateKeyException e) {
      // A concurrent create won the race; PostgreSQL has aborted this transaction.
      TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
      return error(409, "This username is already in use.");
    }
    audit.record(
        actor.id(),
        "STAFF_ACCOUNT_CREATED",
        id,
        role + " account " + username + " created by " + actor.username());

    Map<String, Object> body = new LinkedHashMap<>();
    body.put("account", findById(id).orElseThrow().toView());
    body.put("defaultPassword", StaffSecrets.DEFAULT_STAFF_PASSWORD);
    return ServiceResult.created(body);
  }

  @Transactional
  public ServiceResult<Map<String, Object>> resetPassword(
      StaffPrincipal actor, String rawUsername) {
    Optional<Account> found = findActiveForUpdate(normalizeUsername(rawUsername));
    if (found.isEmpty()) return error(404, "Active staff account not found.");
    Account account = found.get();

    repository.update(
        "UPDATE staff_users SET password_hash = ?, must_change_password = TRUE, updated_at = now() WHERE id = ?",
        passwordEncoder.encode(StaffSecrets.DEFAULT_STAFF_PASSWORD),
        account.id());
    revokeSessions(account.id());
    audit.record(
        actor.id(),
        "STAFF_PASSWORD_RESET",
        account.id(),
        "Password reset for " + account.username() + " by " + actor.username());

    Map<String, Object> body = new LinkedHashMap<>();
    body.put("username", account.username());
    body.put("defaultPassword", StaffSecrets.DEFAULT_STAFF_PASSWORD);
    return ServiceResult.ok(body);
  }

  /** Soft delete: keeps the row so foreign keys and audit history stay intact. */
  @Transactional
  public ServiceResult<Map<String, Object>> deactivate(StaffPrincipal actor, String rawUsername) {
    Optional<Account> found = findActiveForUpdate(normalizeUsername(rawUsername));
    if (found.isEmpty()) return error(404, "Active staff account not found.");
    Account account = found.get();
    if (account.id().equals(actor.id()))
      return error(409, "You cannot deactivate the account you are signed in with.");
    if ("ADMIN".equals(account.role())) {
      List<UUID> activeAdmins =
          repository.queryForList(
              "SELECT id FROM staff_users WHERE role = 'ADMIN' AND active FOR UPDATE", UUID.class);
      if (activeAdmins.size() <= 1)
        return error(409, "The last active administrator cannot be deactivated.");
    }

    repository.update(
        "UPDATE staff_users SET active = FALSE, deactivated_at = now(), updated_at = now() WHERE id = ?",
        account.id());
    revokeSessions(account.id());
    audit.record(
        actor.id(),
        "STAFF_ACCOUNT_DEACTIVATED",
        account.id(),
        "Account " + account.username() + " deactivated by " + actor.username());
    return ServiceResult.ok(Map.of("account", findById(account.id()).orElseThrow().toView()));
  }

  private boolean usernameTaken(String username) {
    Integer count =
        repository.queryForObject(
            "SELECT count(*) FROM staff_users WHERE lower(username) = ?", Integer.class, username);
    return count != null && count > 0;
  }

  private Optional<Account> findById(UUID id) {
    return repository
        .query("SELECT " + ACCOUNT_COLUMNS + " FROM staff_users WHERE id = ?", ACCOUNT_MAPPER, id)
        .stream()
        .findFirst();
  }

  private Optional<Account> findActiveForUpdate(String username) {
    return repository
        .query(
            "SELECT "
                + ACCOUNT_COLUMNS
                + " FROM staff_users WHERE lower(username) = ? AND active FOR UPDATE",
            ACCOUNT_MAPPER,
            username)
        .stream()
        .findFirst();
  }

  private void revokeSessions(UUID staffUserId) {
    repository.update(
        "UPDATE staff_sessions SET revoked_at = now() WHERE staff_user_id = ? AND revoked_at IS NULL",
        staffUserId);
  }

  private record Account(
      UUID id,
      String username,
      String displayName,
      String role,
      boolean active,
      boolean mustChangePassword,
      String createdAt) {
    Map<String, Object> toView() {
      Map<String, Object> view = new LinkedHashMap<>();
      view.put("username", username);
      view.put("displayName", displayName);
      view.put("role", role);
      view.put("active", active);
      view.put("mustChangePassword", mustChangePassword);
      view.put("createdAt", createdAt);
      return view;
    }
  }
}
