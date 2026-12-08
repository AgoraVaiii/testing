package com.clinic.api;

/** PostgreSQL-mode in-process database for tests and local development. Never touches Supabase. */
public final class TestDatabase {
  private static final String JDBC_URL =
      "jdbc:h2:mem:clinic;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1"
          + ";INIT=CREATE DOMAIN IF NOT EXISTS TIMESTAMPTZ AS TIMESTAMP WITH TIME ZONE"
          + "\\;CREATE DOMAIN IF NOT EXISTS JSONB AS VARCHAR";

  private TestDatabase() {}

  public static String jdbcUrl(int port) {
    return JDBC_URL;
  }

  public static String jdbcUrl() {
    return JDBC_URL;
  }
}
