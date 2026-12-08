package com.clinic.api;

import org.springframework.boot.SpringApplication;

/**
 * Runs the API against a throwaway embedded PostgreSQL instead of Supabase, for local manual
 * testing. Data is lost when the process stops. Start with:
 *
 * <pre>
 * ./mvnw spring-boot:test-run -Dspring-boot.run.main-class=com.clinic.api.LocalDevServer
 * </pre>
 *
 * Set ADMIN_USERNAME and ADMIN_INITIAL_PASSWORD in the environment first to get an administrator.
 */
public final class LocalDevServer {
  private LocalDevServer() {}

  public static void main(String[] args) {
    // Random free port by default; pass -Dlocaldb.port=NNNN to pin one.
    String url = TestDatabase.jdbcUrl(Integer.parseInt(System.getProperty("localdb.port", "0")));
    System.setProperty("spring.datasource.url", url);
    System.setProperty("spring.datasource.driver-class-name", "org.h2.Driver");
    System.setProperty("spring.datasource.username", "sa");
    System.setProperty("spring.datasource.password", "");
    SpringApplication.run(ClinicApiApplication.class, args);
  }
}
