package com.clinic.api.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.clinic.api.IntegrationTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

class StaffAuthIntegrationTests extends IntegrationTestSupport {
  @Autowired StaffAccountService accountService;

  // ------------------------------------------------------------------ bootstrap

  @Test
  void bootstrapCreatedTheFirstAdminWithBcryptHashAndAudit() {
    List<String> roles =
        jdbc.queryForList("SELECT role FROM staff_users WHERE username = ?", String.class, ADMIN);
    assertThat(roles).containsExactly("ADMIN");
    Integer audits =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM audit_logs a JOIN staff_users u ON u.id = a.entity_id
            WHERE u.username = ? AND a.action = 'STAFF_ACCOUNT_CREATED' AND a.actor_id IS NOT NULL
            """,
            Integer.class,
            ADMIN);
    assertThat(audits).isEqualTo(1);
  }

  // ------------------------------------------------------------------ login

  @Test
  void loginSuccessReturnsOpaqueTokenAndUserWithoutHash() throws Exception {
    adminToken();
    MvcResult result = login(ADMIN, ADMIN_PASSWORD);
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    String body = body(result);
    String token = JsonPath.read(body, "$.token");
    assertThat(token).matches("[A-Za-z0-9_-]{43}");
    assertThat((String) JsonPath.read(body, "$.user.role")).isEqualTo("ADMIN");
    assertThat((Boolean) JsonPath.read(body, "$.user.mustChangePassword")).isFalse();
    assertThat((String) JsonPath.read(body, "$.expiresAt")).isNotBlank();
    assertThat(body).doesNotContain("password_hash").doesNotContain("$2a$");

    // Only the SHA-256 of the token is stored.
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM staff_sessions WHERE token_hash = ?",
                Integer.class,
                StaffSecrets.hashToken(token)))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM staff_sessions WHERE token_hash = ?", Integer.class, token))
        .isZero();

    MvcResult me = getWithToken("/api/staff/auth/me", token);
    assertThat(me.getResponse().getStatus()).isEqualTo(200);
    assertThat((String) JsonPath.read(body(me), "$.username")).isEqualTo(ADMIN);
  }

  @Test
  void loginFailureUsesSameGenericErrorForUnknownUserAndWrongPassword() throws Exception {
    adminToken();
    MvcResult wrongPassword = login(ADMIN, "not-the-password");
    MvcResult unknownUser =
        login("nobody." + UUID.randomUUID().toString().substring(0, 6), "whatever-123");
    assertThat(wrongPassword.getResponse().getStatus()).isEqualTo(401);
    assertThat(unknownUser.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(wrongPassword))
        .isEqualTo(body(unknownUser))
        .contains("Incorrect username or password.");
  }

  @Test
  void fiveFailedLoginsLockTheUsername() throws Exception {
    String admin = adminToken();
    String[] account = createAccount(admin, "DOCTOR");
    for (int i = 0; i < 5; i++)
      assertThat(login(account[0], "wrong-password-" + i).getResponse().getStatus()).isEqualTo(401);
    MvcResult locked = login(account[0], account[1]);
    assertThat(locked.getResponse().getStatus()).isEqualTo(429);
    assertThat(body(locked)).contains("Too many failed sign-in attempts");
  }

  // ------------------------------------------------------------------ tokens

  @Test
  void missingOrInvalidTokenGets401Json() throws Exception {
    MvcResult missing = mvc.perform(get("/api/demo/state")).andReturn();
    assertThat(missing.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(missing)).contains("\"error\"");

    MvcResult invalid = getWithToken("/api/demo/state", "not-a-real-token");
    assertThat(invalid.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(invalid)).contains("Your session expired");
  }

  @Test
  void expiredTokenIsRejected() throws Exception {
    String token = adminToken();
    assertThat(getWithToken("/api/staff/auth/me", token).getResponse().getStatus()).isEqualTo(200);
    jdbc.update(
        "UPDATE staff_sessions SET expires_at = ? WHERE token_hash = ?",
        Timestamp.from(Instant.now().minusSeconds(60).truncatedTo(ChronoUnit.SECONDS)),
        StaffSecrets.hashToken(token));
    MvcResult expired = getWithToken("/api/staff/auth/me", token);
    assertThat(expired.getResponse().getStatus()).isEqualTo(401);
    assertThat(body(expired)).contains("\"error\"");
  }

  @Test
  void logoutRevokesTheToken() throws Exception {
    String token = adminToken();
    assertThat(
            mvc.perform(withToken(post("/api/staff/auth/logout"), token))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(204);
    assertThat(getWithToken("/api/staff/auth/me", token).getResponse().getStatus()).isEqualTo(401);
  }

  // ------------------------------------------------------------------ roles

  @Test
  void clinicianGets403OnAdminEndpoint() throws Exception {
    String clinician = readyToken(adminToken(), "CLINICIAN");
    MvcResult result = getWithToken("/api/staff/accounts", clinician);
    assertThat(result.getResponse().getStatus()).isEqualTo(403);
    assertThat(body(result)).contains("You do not have permission");
    assertThat(getWithToken("/api/demo/state", clinician).getResponse().getStatus()).isEqualTo(200);
  }

  @Test
  void workflowActionsAreRestrictedByRole() throws Exception {
    String admin = adminToken();
    String clinician = readyToken(admin, "CLINICIAN");
    String doctor = readyToken(admin, "DOCTOR");
    String dentist = readyToken(admin, "DENTIST");
    String id = UUID.randomUUID().toString();
    String accept = "/api/demo/clinic-requests/" + id + "/accept";

    assertThat(status(post(accept), doctor)).isEqualTo(403);
    assertThat(status(post(accept), dentist)).isEqualTo(403);
    assertThat(status(post(accept), clinician)).isNotIn(401, 403);
    assertThat(status(post(accept), admin)).isNotIn(401, 403);
    assertThat(
            mvc.perform(post(accept).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(401);

    String doctorDone = "/api/demo/clinic-requests/specialist-queue/" + id + "/complete-doctor";
    String dentistDone = "/api/demo/clinic-requests/specialist-queue/" + id + "/complete-dentist";
    assertThat(status(post(doctorDone), clinician)).isEqualTo(403);
    assertThat(status(post(doctorDone), doctor)).isNotIn(401, 403);
    assertThat(status(post(dentistDone), doctor)).isEqualTo(403);
    assertThat(status(post(dentistDone), dentist)).isNotIn(401, 403);

    // Workflow writes without an explicit rule are refused for everyone.
    assertThat(status(post("/api/demo/clinic-requests/" + id + "/unknown-action"), admin))
        .isEqualTo(403);
    assertThat(status(post("/api/demo/clinic-requests//accept"), clinician)).isIn(400, 403);
  }

  @Test
  void patientEndpointsStayPublic() throws Exception {
    assertThat(
            mvc.perform(get("/api/demo/requests/NO-SUCH-CODE"))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(404);
  }

  // ------------------------------------------------------------------ must change password

  @Test
  void mustChangePasswordUserMayOnlyChangePasswordOrLogOut() throws Exception {
    String[] account = createAccount(adminToken(), "CLINICIAN");
    MvcResult loginResult = login(account[0], account[1]);
    assertThat((Boolean) JsonPath.read(body(loginResult), "$.user.mustChangePassword")).isTrue();
    String token = token(loginResult);

    MvcResult blocked = getWithToken("/api/demo/state", token);
    assertThat(blocked.getResponse().getStatus()).isEqualTo(403);
    assertThat(body(blocked)).contains("Change your temporary password");
    assertThat(getWithToken("/api/staff/auth/me", token).getResponse().getStatus()).isEqualTo(403);
    assertThat(status(post("/api/demo/clinic-requests/" + UUID.randomUUID() + "/accept"), token))
        .isEqualTo(403);

    MvcResult tooShort = changePassword(token, account[1], "short");
    assertThat(tooShort.getResponse().getStatus()).isEqualTo(400);
    MvcResult wrongCurrent = changePassword(token, "wrong-current", "Long-Enough-Pass1");
    assertThat(wrongCurrent.getResponse().getStatus()).isEqualTo(400);

    MvcResult changed = changePassword(token, account[1], "Long-Enough-Pass1");
    assertThat(changed.getResponse().getStatus()).isEqualTo(200);
    assertThat((Boolean) JsonPath.read(body(changed), "$.user.mustChangePassword")).isFalse();
    assertThat(getWithToken("/api/demo/state", token).getResponse().getStatus()).isEqualTo(200);
    assertThat(login(account[0], account[1]).getResponse().getStatus()).isEqualTo(401);
    assertThat(login(account[0], "Long-Enough-Pass1").getResponse().getStatus()).isEqualTo(200);
  }

  @Test
  void changePasswordRevokesOtherSessionsAndIsAudited() throws Exception {
    String admin = adminToken();
    String first = token(login(ADMIN, ADMIN_PASSWORD));
    assertThat(
            changePassword(admin, ADMIN_PASSWORD, "Another-Admin-Pass2").getResponse().getStatus())
        .isEqualTo(200);
    assertThat(getWithToken("/api/staff/auth/me", admin).getResponse().getStatus()).isEqualTo(200);
    assertThat(getWithToken("/api/staff/auth/me", first).getResponse().getStatus()).isEqualTo(401);
    assertThat(
            jdbc.queryForObject(
                """
            SELECT count(*) FROM audit_logs a JOIN staff_users u ON u.id = a.actor_id
            WHERE u.username = ? AND a.action = 'STAFF_PASSWORD_CHANGED'
            """,
                Integer.class,
                ADMIN))
        .isPositive();
  }

  // ------------------------------------------------------------------ passwords

  @Test
  void passwordsAreStoredOnlyAsBcryptHashesAndNeverReturned() throws Exception {
    String admin = adminToken();
    String[] account = createAccount(admin, "DENTIST");
    String temporaryPassword = account[1];
    assertThat(temporaryPassword)
        .isEqualTo(StaffSecrets.DEFAULT_STAFF_PASSWORD)
        .isEqualTo("123456789");

    String hash =
        jdbc.queryForObject(
            "SELECT password_hash FROM staff_users WHERE username = ?", String.class, account[0]);
    assertThat(hash).matches("^\\$2[aby]\\$\\d{2}\\$.{53}$").doesNotContain(temporaryPassword);
    assertThat(passwordEncoder.matches(temporaryPassword, hash)).isTrue();
    assertThat(
            jdbc.queryForObject(
                "SELECT must_change_password FROM staff_users WHERE username = ?",
                Boolean.class,
                account[0]))
        .isTrue();

    String list = body(getWithToken("/api/staff/accounts", admin));
    assertThat(list)
        .contains(account[0])
        .doesNotContain("$2a$")
        .doesNotContain("passwordHash")
        .doesNotContain(temporaryPassword);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE summary LIKE ?",
                Integer.class,
                "%" + temporaryPassword + "%"))
        .isZero();
    Integer created =
        jdbc.queryForObject(
            """
            SELECT count(*) FROM audit_logs a JOIN staff_users u ON u.id = a.entity_id
            WHERE u.username = ? AND a.action = 'STAFF_ACCOUNT_CREATED' AND a.actor_id IS NOT NULL
            """,
            Integer.class,
            account[0]);
    assertThat(created).isEqualTo(1);
  }

  // ------------------------------------------------------------------ admin account management

  @Test
  void duplicateUsernamesAreRejectedCaseInsensitively() throws Exception {
    String admin = adminToken();
    String[] account = createAccount(admin, "CLINICIAN");
    MvcResult duplicate =
        mvc.perform(
                withToken(post("/api/staff/accounts"), admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json(
                            "displayName",
                            "Other",
                            "username",
                            account[0].toUpperCase(),
                            "role",
                            "DOCTOR")))
            .andReturn();
    assertThat(duplicate.getResponse().getStatus()).isEqualTo(409);

    MvcResult adminRole =
        mvc.perform(
                withToken(post("/api/staff/accounts"), admin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json("displayName", "Sneaky", "username", "sneaky.admin", "role", "ADMIN")))
            .andReturn();
    assertThat(adminRole.getResponse().getStatus()).isEqualTo(400);
  }

  @Test
  void resetPasswordRestoresDefaultPasswordAndRevokesSessions() throws Exception {
    String admin = adminToken();
    String[] account = createAccount(admin, "DOCTOR");
    String userToken = token(login(account[0], account[1]));
    assertThat(changePassword(userToken, account[1], "Doctor-Own-Pass1").getResponse().getStatus())
        .isEqualTo(200);

    MvcResult reset =
        mvc.perform(withToken(post("/api/staff/accounts/" + account[0] + "/reset-password"), admin))
            .andReturn();
    assertThat(reset.getResponse().getStatus()).isEqualTo(200);
    String defaultPassword = JsonPath.read(body(reset), "$.defaultPassword");
    assertThat(defaultPassword).isEqualTo("123456789");
    assertThat(getWithToken("/api/staff/auth/me", userToken).getResponse().getStatus())
        .isEqualTo(401);
    assertThat(login(account[0], "Doctor-Own-Pass1").getResponse().getStatus()).isEqualTo(401);
    MvcResult relogin = login(account[0], defaultPassword);
    assertThat((Boolean) JsonPath.read(body(relogin), "$.user.mustChangePassword")).isTrue();
    assertThat(
            jdbc.queryForObject(
                """
            SELECT count(*) FROM audit_logs a JOIN staff_users u ON u.id = a.entity_id
            WHERE u.username = ? AND a.action = 'STAFF_PASSWORD_RESET' AND a.actor_id IS NOT NULL
            """,
                Integer.class,
                account[0]))
        .isEqualTo(1);
  }

  @Test
  void deactivateIsSoftAndRevokesTokens() throws Exception {
    String admin = adminToken();
    String[] account = createAccount(admin, "CLINICIAN");
    String userToken = token(login(account[0], account[1]));

    MvcResult result =
        mvc.perform(withToken(delete("/api/staff/accounts/" + account[0]), admin)).andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat((Boolean) JsonPath.read(body(result), "$.account.active")).isFalse();
    assertThat(
            jdbc.queryForObject(
                "SELECT deactivated_at IS NOT NULL FROM staff_users WHERE username = ?",
                Boolean.class,
                account[0]))
        .isTrue();
    assertThat(getWithToken("/api/staff/auth/me", userToken).getResponse().getStatus())
        .isEqualTo(401);
    assertThat(login(account[0], account[1]).getResponse().getStatus()).isEqualTo(401);
    assertThat(
            mvc.perform(withToken(delete("/api/staff/accounts/" + account[0]), admin))
                .andReturn()
                .getResponse()
                .getStatus())
        .isEqualTo(404);
  }

  @Test
  void adminCannotDeactivateThemself() throws Exception {
    String admin = adminToken();
    MvcResult self =
        mvc.perform(withToken(delete("/api/staff/accounts/" + ADMIN), admin)).andReturn();
    assertThat(self.getResponse().getStatus()).isEqualTo(409);
    assertThat(body(self)).contains("signed in with");
  }

  @Test
  void lastActiveAdminCannotBeDeactivated() throws Exception {
    adminToken();
    // Through the API the self check fires first, so exercise the guard with another actor id.
    StaffPrincipal otherActor =
        new StaffPrincipal(UUID.randomUUID(), UUID.randomUUID(), "other", "Other", "ADMIN", false);
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM staff_users WHERE role = 'ADMIN' AND active", Integer.class))
        .isEqualTo(1);
    var refused = accountService.deactivate(otherActor, ADMIN);
    assertThat(refused.status()).isEqualTo(409);
    assertThat(refused.body().get("error").toString()).contains("last active administrator");

    // With a second active admin, an admin may be deactivated.
    String second = "admin2." + UUID.randomUUID().toString().substring(0, 6);
    jdbc.update(
        "INSERT INTO staff_users(username, display_name, password_hash, role) VALUES (?, 'Second', ?, 'ADMIN')",
        second,
        passwordEncoder.encode("Second-Admin-1"));
    MvcResult allowed =
        mvc.perform(withToken(delete("/api/staff/accounts/" + second), adminToken())).andReturn();
    assertThat(allowed.getResponse().getStatus()).isEqualTo(200);
  }

  // ------------------------------------------------------------------ CORS

  @Test
  void corsPreflightAllowsAuthorizationHeaderFromVercel() throws Exception {
    MvcResult result =
        mvc.perform(
                options("/api/staff/accounts/someone")
                    .header(HttpHeaders.ORIGIN, "https://clinic-management-system-3cu6.vercel.app")
                    .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "DELETE")
                    .header(
                        HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"))
            .andReturn();
    assertThat(result.getResponse().getStatus()).isEqualTo(200);
    assertThat(result.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS))
        .contains("DELETE");
    assertThat(result.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS))
        .containsIgnoringCase("authorization");
  }

  private MvcResult changePassword(String token, String current, String next) throws Exception {
    return mvc.perform(
            withToken(post("/api/staff/auth/change-password"), token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("currentPassword", current, "newPassword", next)))
        .andReturn();
  }

  private int status(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      String token)
      throws Exception {
    return mvc.perform(
            withToken(request, token).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andReturn()
        .getResponse()
        .getStatus();
  }
}
