# Backend package layout

The backend keeps the existing Spring JDBC and Flyway setup. It does not use JPA to write application data.

- `com.clinic.api.controller` contains the HTTP adapters. These retain the existing `/api/demo/...` routes and request/response shapes.
- `com.clinic.api.service` contains booking validation, transaction orchestration, queue transitions, and role routing.
- `com.clinic.api.repository` is the JDBC persistence gateway. Domain row lookup and inserts use repository operations; the clinic services use this gateway for the existing PostgreSQL queries and updates.
- `com.clinic.api.entity` contains typed records describing persisted database rows. These are JDBC row models rather than Hibernate-managed `@Entity` classes.
- `com.clinic.api.dto` contains HTTP request and response records; DTOs are kept separate from persisted row models.

Workflow behavior remains aligned with the current frontend: medical services route to the doctor, dental consultations route to the dentist, and dental chart values use tooth numbers 1–32. No schema migration, seed data, or appointment scheduling behavior is introduced by this package refactor.
