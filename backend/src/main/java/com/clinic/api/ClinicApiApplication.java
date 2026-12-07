package com.clinic.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

// Staff sign in with bearer tokens (see com.clinic.api.staff); no in-memory default user is wanted.
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class ClinicApiApplication {

  public static void main(String[] args) {
    SpringApplication.run(ClinicApiApplication.class, args);
  }
}
