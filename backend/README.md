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

On the first successful connection, Flyway applies migrations `V1` through `V6`. Existing migrations V1–V5 must remain unchanged because Supabase has already recorded them. V5 updates the schema without rewriting that history: it removes rows marked `SYNTHETIC`, preserves rows marked `REAL`, and does not create patient records. It also removes the legacy JSON state table and appointment scheduling date/time fields. V6 allows blood type entries up to 50 characters. Stop it with `Ctrl+C` when finished.

## Run the frontend locally

Open a second terminal in `clinic-management-system` and run:

```powershell
npm run dev
```

Vite calls `http://localhost:8080` by default. The Main frontend layout and workflow are retained; this Main version has no appointment-scheduling control.

## Hosting

The deployed frontend needs `VITE_API_BASE_URL` set to the public HTTPS origin of the Spring Boot API. The backend host needs `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, and `DB_POOL_SIZE=3` as private environment variables. Never put the Supabase password in a `VITE_` variable.

The Vercel project is managed by your teammate, so its deployment settings may need to be changed by them. Code changes on this branch do not automatically set Vercel environment variables or deploy the backend.

## Security status

The existing staff sign-in and staff-account management are still browser-local in this frontend. Do not enter real patient medical information or expose the API publicly until server-side staff authentication and authorization are connected.

