# Spring Boot + Supabase setup

## What this backend does

- Uses PostgreSQL tables in Supabase, with Flyway migrations under `src/main/resources/db/migration`.
- Creates relational tables for staff, patients, health profiles, requests, answers, appointments, visits, dental exams, tooth findings, and audit events.
- Adds no demo or synthetic records. Migration V5 removes existing rows marked `SYNTHETIC`, removes the legacy `clinic_state` JSON table, and removes appointment date/time scheduling columns.
- Patient bookings and clinic workflow actions are saved as relational rows.

## Connect locally (PowerShell)

1. In Supabase, open the target project and select **Connect**. Use the Session pooler shown in `.env.example`. Keep the database password private.
2. Open PowerShell in this `backend` folder.
3. Set the values in that terminal, replacing only the host and username with the values from your project:

```powershell
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://aws-1-ap-southeast-1.pooler.supabase.com:5432/postgres?sslmode=require"
$env:SPRING_DATASOURCE_USERNAME = "postgres.gnxcuycxfozfuqtwtrcx"
$securePassword = Read-Host "Supabase database password" -AsSecureString
$env:SPRING_DATASOURCE_PASSWORD = [System.Net.NetworkCredential]::new("", $securePassword).Password
$env:DB_POOL_SIZE = "3"
```

4. Start the API:

```powershell
.\mvnw.cmd spring-boot:run
```

On the first successful connection, Flyway applies migrations `V1` through `V7`. Existing migrations V1–V6 must remain unchanged because Supabase has already recorded them. V5 updates the schema without rewriting that history: it removes rows marked `SYNTHETIC`, preserves rows marked `REAL`, and does not create patient records. It also removes the legacy JSON state table and appointment scheduling date/time fields. V6 allows blood type entries up to 50 characters. V7 adds the `staff_sessions` table for staff sign-in. Stop it with `Ctrl+C` when finished.

## Staff accounts and sign-in

Staff accounts live in the `staff_users` table. Passwords are stored only as BCrypt hashes.

### First administrator

On startup, if no active `ADMIN` account exists, the API creates one from two environment variables:

| Variable | Purpose |
| --- | --- |
| `ADMIN_USERNAME` | Username of the first administrator (3–40 characters: `a-z`, `0-9`, `.`, `_`, `-`). |
| `ADMIN_INITIAL_PASSWORD` | Initial password, at least 8 characters. The administrator must change it at first sign-in. |

If either variable is missing, the API logs a warning and creates no account. Once an active administrator exists, the variables are ignored, so you can remove `ADMIN_INITIAL_PASSWORD` from the host after the first start. Set them in PowerShell like the database values:

```powershell
$env:ADMIN_USERNAME = "admin"
$secureAdmin = Read-Host "Initial admin password" -AsSecureString
$env:ADMIN_INITIAL_PASSWORD = [System.Net.NetworkCredential]::new("", $secureAdmin).Password
```

### How sign-in works

- `POST /api/staff/auth/login` returns a random bearer token that expires after 12 hours. Only its SHA-256 hash is stored in `staff_sessions`.
- The frontend sends `Authorization: Bearer <token>` on every staff request. Cookies are not used.
- Administrators create accounts and reset passwords. Both set the default password `123456789` for every role (`StaffSecrets.DEFAULT_STAFF_PASSWORD`). The staff member must change it before they can do anything except change the password or log out.
- Deleting an account deactivates it (`active = false`). The row stays so visit and audit history keep their links.
- After 5 failed sign-ins for a username within 15 minutes, that username is locked for 15 minutes. This limit is kept in memory per API instance.

| Endpoint | Who |
| --- | --- |
| `POST /api/demo/requests`, `GET /api/demo/requests/{code}`, `POST /api/staff/auth/login` | Public |
| `POST /api/staff/auth/logout`, `POST /api/staff/auth/change-password` | Any signed-in staff |
| `GET /api/staff/auth/me`, `GET /api/demo/state`, `GET /api/demo/medical-records`, `GET /api/demo/clinic-requests/**` | Signed-in staff who changed their temporary password |
| `POST /api/demo/clinic-requests/{id}/accept`, `decline`, `cancel`, `complete-intake` | Clinician or administrator |
| `POST .../specialist-queue/{id}/complete-doctor` | Doctor |
| `POST .../specialist-queue/{id}/complete-dentist` | Dentist |
| `/api/staff/accounts/**` | Administrator |

## Tests and local run without Supabase

`.\mvnw.cmd test` starts an embedded PostgreSQL (downloaded once by Maven), applies all migrations, and runs the tests. It does not connect to Supabase.

To try the API locally against a throwaway embedded database (data is lost when it stops):

```powershell
$env:ADMIN_USERNAME = "admin"
$env:ADMIN_INITIAL_PASSWORD = "choose-a-local-password"
.\mvnw.cmd spring-boot:test-run "-Dspring-boot.run.main-class=com.clinic.api.LocalDevServer"
```

## Run the frontend locally

Open a second terminal in `clinic-management-system` and run:

```powershell
npm run dev
```

Vite calls `http://localhost:8080` by default. The Main frontend layout and workflow are retained; this Main version has no appointment-scheduling control.

## Hosting

The deployed frontend needs `VITE_API_BASE_URL` set to the public HTTPS origin of the Spring Boot API. The backend host needs `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `DB_POOL_SIZE=3`, `ADMIN_USERNAME`, and `ADMIN_INITIAL_PASSWORD` as private environment variables. Never put the Supabase password or the admin password in a `VITE_` variable.

The Vercel project is managed by your teammate, so its deployment settings may need to be changed by them. Code changes on this branch do not automatically set Vercel environment variables or deploy the backend.

## Security status

Staff sign-in and account management are server-side (see above). Patient data endpoints require a signed-in staff token. The failed-login limit is in memory, so it resets when the API restarts and is not shared between multiple instances.

