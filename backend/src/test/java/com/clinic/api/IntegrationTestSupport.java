package com.clinic.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Boots the full app against an embedded PostgreSQL with Flyway migrations V1..latest applied. */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTestSupport {
  protected static final String ADMIN = "admin";
  protected static final String ADMIN_INITIAL_PASSWORD = "Initial-Admin-Pass1";
  protected static final String ADMIN_PASSWORD = "Admin-Known-Pass1";

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", TestDatabase::jdbcUrl);
    registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
    registry.add("spring.datasource.username", () -> "sa");
    registry.add("spring.datasource.password", () -> "");
    registry.add("spring.flyway.locations", () -> "classpath:testdb/migration");
    registry.add("ADMIN_USERNAME", () -> ADMIN);
    registry.add("ADMIN_INITIAL_PASSWORD", () -> ADMIN_INITIAL_PASSWORD);
  }

  @Autowired protected MockMvc mvc;
  @Autowired protected JdbcTemplate jdbc;
  @Autowired protected PasswordEncoder passwordEncoder;

  /** Puts the bootstrap admin into a known, already-changed password state and signs in. */
  protected String adminToken() throws Exception {
    jdbc.update(
        "UPDATE staff_users SET password_hash = ?, must_change_password = FALSE WHERE username = ?",
        passwordEncoder.encode(ADMIN_PASSWORD),
        ADMIN);
    return token(login(ADMIN, ADMIN_PASSWORD));
  }

  protected MvcResult login(String username, String password) throws Exception {
    return mvc.perform(
            post("/api/staff/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("username", username, "password", password)))
        .andReturn();
  }

  /** Creates an account as admin and returns {username, defaultPassword}. */
  protected String[] createAccount(String adminToken, String role) throws Exception {
    String username = role.toLowerCase() + "." + UUID.randomUUID().toString().substring(0, 8);
    MvcResult result =
        mvc.perform(
                withToken(post("/api/staff/accounts"), adminToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        json("displayName", "Test " + role, "username", username, "role", role)))
            .andReturn();
    if (result.getResponse().getStatus() != 201)
      throw new AssertionError("create failed: " + body(result));
    return new String[] {username, JsonPath.read(body(result), "$.defaultPassword")};
  }

  /**
   * Creates an account, signs in with the temporary password, changes it, and returns a fully
   * usable token.
   */
  protected String readyToken(String adminToken, String role) throws Exception {
    String[] account = createAccount(adminToken, role);
    String temporaryToken = token(login(account[0], account[1]));
    MvcResult changed =
        mvc.perform(
                withToken(post("/api/staff/auth/change-password"), temporaryToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json("currentPassword", account[1], "newPassword", "Chosen-Pass-123")))
            .andReturn();
    if (changed.getResponse().getStatus() != 200)
      throw new AssertionError("change failed: " + body(changed));
    return temporaryToken;
  }

  protected MvcResult getWithToken(String path, String token) throws Exception {
    return mvc.perform(withToken(get(path), token)).andReturn();
  }

  protected static MockHttpServletRequestBuilder withToken(
      MockHttpServletRequestBuilder request, String token) {
    return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
  }

  protected static String token(MvcResult loginResult) throws Exception {
    if (loginResult.getResponse().getStatus() != 200)
      throw new AssertionError("login failed: " + body(loginResult));
    return JsonPath.read(body(loginResult), "$.token");
  }

  protected static String body(MvcResult result) throws Exception {
    return result.getResponse().getContentAsString();
  }

  /** Builds a flat JSON object from key/value pairs (test values contain no quotes). */
  protected static String json(String... pairs) {
    StringBuilder out = new StringBuilder("{");
    for (int i = 0; i < pairs.length; i += 2) {
      if (i > 0) out.append(',');
      out.append('"').append(pairs[i]).append("\":\"").append(pairs[i + 1]).append('"');
    }
    return out.append('}').toString();
  }
}
