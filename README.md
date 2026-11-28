# LogiFleet Fleet Operations Platform

LogiFleet is a Spring Boot microservices application for fleet tracking, trip dispatch, and maintenance management.

## Services

| Service | Port | Responsibility |
|---|---:|---|
| Eureka Server | 8761 | Service registry |
| Auth Service | 8081 | User registration, login, and JWT issuing |
| Vehicle Service | 8082 | Vehicle records, locations, and availability |
| Maintenance Service | 8083 | Maintenance work orders |
| Trip Service | 8084 | Trip lifecycle and vehicle/maintenance coordination |
| API Gateway | 8080 | Client entry point and service-discovered routing |

Business services use MySQL and register with Eureka. Client requests should normally go through the API Gateway at `http://localhost:8080`.

## Prerequisites

For running services directly on Windows, install:

- Java 21
- MySQL 8.x, running on port `3306`
- Postman (for the API walkthrough)

Maven is included through the Maven Wrapper (`mvnw.cmd`); a separate Maven installation is not required.

Alternatively, install Docker Desktop with Docker Compose to run the containerized setup.

## Configure and run locally

### Configure credentials and JWT signing key

The database password and JWT signing key are not stored in application properties. Before starting services directly, set these variables in Windows **User** environment variables, then open new PowerShell terminals:

- `DB_USERNAME`: MySQL account (defaults to `root`)
- `DB_PASSWORD`: that account's password
- `APP_JWT_SECRET`: a private random value of at least 32 characters; use exactly the same value for every service

To generate a suitable signing key in PowerShell:

```powershell
$bytes = [byte[]]::new(48)
[System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
[Environment]::SetEnvironmentVariable("APP_JWT_SECRET", [Convert]::ToBase64String($bytes), "User")
```

Set `DB_USERNAME` and `DB_PASSWORD` in the same Windows environment-variable settings. Restart PowerShell/VS Code terminals after setting them. `DB_PASSWORD` and `APP_JWT_SECRET` are required; the applications will fail to start if they are missing. Never commit actual credentials or signing keys.

### 1. Create the database

Create the database using MySQL Workbench or a MySQL command prompt:

```sql
CREATE DATABASE IF NOT EXISTS logifleet_db;
```

The services create or update their tables at startup. The configured `DB_USERNAME` and `DB_PASSWORD` must match your local MySQL account.

### 2. Build and test

Open PowerShell in the project root and run:

```powershell
.\mvnw.cmd clean verify
```

To package without running tests:

```powershell
.\mvnw.cmd clean package -DskipTests
```

### 3. Start the services

Open a separate PowerShell terminal in the project root for each command. Start Eureka first, then the business services, and the Gateway last. Wait for each service to log `Started ...Application` before moving to the next terminal.

**Terminal 1 — Eureka:**

```powershell
.\mvnw.cmd -pl eureka-server spring-boot:run
```

**Terminal 2 — Auth:**

```powershell
.\mvnw.cmd -pl auth-service spring-boot:run
```

**Terminal 3 — Vehicle:**

```powershell
.\mvnw.cmd -pl vehicle-service spring-boot:run
```

**Terminal 4 — Maintenance:**

```powershell
.\mvnw.cmd -pl maintenance-service spring-boot:run
```

**Terminal 5 — Trip:**

```powershell
.\mvnw.cmd -pl trip-service spring-boot:run
```

**Terminal 6 — API Gateway:**

```powershell
.\mvnw.cmd -pl api-gateway spring-boot:run
```

Open [Eureka](http://localhost:8761) and confirm the services register. The Eureka Server itself does not register as a client. Use `http://localhost:8080` as the base URL for API calls.

### Run the React frontend

The standalone React application is in the `frontend/` folder. In a separate PowerShell terminal from the project root, run:

```powershell
Set-Location .\frontend
npm install
npm run dev
```

Open the Vite URL shown in the terminal (by default, `http://localhost:5173`). The sign-in and create-account pages call `/auth/login` and `/auth/register`; authenticated dashboards load the data allowed by the account's role. Vite proxies `/auth`, `/vehicles`, `/trips`, and `/maintenance` to the API Gateway at `http://localhost:8080` during development. Start Eureka, the Auth, Vehicle, Trip, and Maintenance services, and the API Gateway before testing the full flow. New accounts start with the `USER` role and can request trips; administrators can change roles from the dashboard. Login state is held in `sessionStorage`, so refreshes keep the user signed in and signing out or closing the tab clears the session. The development proxy is not used in production, so configure the production web server to route those paths to the API Gateway. To create a production build, run `npm run build` from `frontend/`.

### Docker Compose alternative

Before starting Compose, copy `.env.example` to `.env` and replace the MySQL root password and shared JWT signing key. The `.env` file is ignored by Git. From the project root, run:

```powershell
Copy-Item .env.example .env
notepad .env
docker compose up --build
```

This starts MySQL and the application containers, waiting for MySQL readiness before starting business services. On shutdown, use `Ctrl+C`; to remove the containers while preserving the database volume, run `docker compose down`.

## Postman walkthrough

This walkthrough uses the Gateway and demonstrates registration/login, JWT authorization, vehicle creation, maintenance checks, and trip status changes.

### 1. Create a Postman environment

Create an environment with these variables:

| Variable | Initial value |
|---|---|
| `baseUrl` | `http://localhost:8080` |
| `token` | *(leave empty)* |
| `userToken` | *(leave empty)* |
| `userId` | *(leave empty)* |
| `vehicleId` | *(leave empty)* |
| `tripId` | *(leave empty)* |
| `maintenanceId` | *(leave empty)* |

For JSON requests, set `Content-Type: application/json`. For protected requests, open Postman's **Authorization** tab, set **Type** to `Bearer`, and set the token field to `{{token}}`. Do not include the word `Bearer` in the token field; Postman adds it.

### 2. Register a user

- Method: `POST`
- URL: `{{baseUrl}}/auth/register`
- Body: **raw → JSON**

```json
{
  "username": "customer1",
  "password": "Dispatch@123"
}
```

Public registration creates only `USER` accounts. The `USER` role can view available vehicles and submit trip requests. Supplying a role other than `USER` is rejected with `400 Bad Request`. Expected response: `201 Created`, containing `token`, `username`, and `role`. In the **Tests** tab, save the token:

```javascript
const body = pm.response.json();
pm.environment.set("userToken", body.token);
```

Registration returns `409 Conflict` if that username already exists. In that case, use the login request below.

### Provision the initial administrator (database owner only)

Register an account through the API first, then bootstrap the first administrator using a trusted MySQL Workbench/admin session:

```sql
USE logifleet_db;
UPDATE users SET role = 'ADMIN' WHERE username = 'admin';
```

Log in again after this initial role change. Afterward, administrators can assign `USER`, `DISPATCHER`, or `ADMIN` roles through the dashboard or the admin-only API. Role changes are included in newly issued JWTs; existing tokens remain valid until they expire (up to 24 hours). Never expose role assignment through public registration.

### 3. Log in (if the user already exists)

- Method: `POST`
- URL: `{{baseUrl}}/auth/login`
- Body: **raw → JSON**

```json
{
  "username": "dispatcher",
  "password": "Dispatch@123"
}
```

Use the provisioned account's username/password. Expected response: `200 OK`. Save the token as `token` for dispatcher/admin requests; keep `userToken` for user requests:

```javascript
const body = pm.response.json();
pm.environment.set("token", body.token);
```

### 4. Check authentication and role permissions

Send a request without authorization:

- Method: `GET`
- URL: `{{baseUrl}}/vehicles`
- Authorization: **No Auth**

Expected response: `401 Unauthorized`. For protected requests, set **Type** to `Bearer` in the Authorization tab and set the token field to `{{token}}`.

For protected requests, set **Type** to `Bearer` in Postman's Authorization tab and use `{{token}}` or `{{userToken}}`. Users can see available vehicles, create trip requests, and view only their own trips. Dispatchers can review all trip requests and accept them, assigning the driver. Use an `ADMIN` token for role management and vehicle/maintenance write requests; a `DISPATCHER` cannot manage accounts or create/edit vehicles or maintenance orders.

### Admin account-role management

Sign in as an administrator and use the **Accounts** dashboard panel to change an account's role to `USER`, `DISPATCHER`, or `ADMIN`. The corresponding API is:

| Method | URL | Purpose |
|---|---|---|
| `GET` | `{{baseUrl}}/auth/users` | List accounts without password data |
| `PATCH` | `{{baseUrl}}/auth/users/{{userId}}/role` | Set a role using `{"role":"DISPATCHER"}`; get `userId` from the account list |
| `DELETE` | `{{baseUrl}}/auth/users/{{userId}}` | Delete an account; trip history is retained |

All account-management endpoints require an `ADMIN` Bearer token. The signed-in administrator cannot delete their own account. New accounts are always created as `USER`; public registration cannot grant elevated roles.

### Customer trip booking and dispatcher acceptance

1. As a user, send `GET {{baseUrl}}/vehicles?status=AVAILABLE` with `userToken`.
2. Submit a trip request:

   - Method: `POST`
   - URL: `{{baseUrl}}/trips/request`
   - Authorization: Bearer `{{userToken}}`
   - Body: **raw → JSON**

   ```json
   {
     "vehicleId": 1,
     "origin": "Bengaluru",
     "destination": "Chennai"
   }
   ```

   The created trip has `tripStatus: "REQUESTED"` and an HTTP `201 Created` response; pending requests do not reserve the vehicle.
3. As a dispatcher, send `GET {{baseUrl}}/trips` with `token` to review requests.
4. Accept a request and assign its driver:

   - Method: `PATCH`
   - URL: `{{baseUrl}}/trips/{{tripId}}/accept`
   - Authorization: Bearer `{{token}}`
   - Body: **raw → JSON**

   ```json
   {
     "driverId": "DRV-101"
   }
   ```

   Acceptance rechecks vehicle availability and maintenance, changes the trip to `ASSIGNED`, and marks the vehicle `ON_TRIP`. Users can use `GET {{baseUrl}}/trips` with `userToken` to see only their own requests.

### 5. Create a vehicle

- Method: `POST`
- URL: `{{baseUrl}}/vehicles`
- Authorization: in the Authorization tab, set **Type** to `Bearer` and enter `{{token}}`.
- Body: **raw → JSON**

```json
{
  "registrationNumber": "KA01AB1234",
  "type": "TRUCK",
  "status": "AVAILABLE",
  "location": "Bengaluru"
}
```

Expected response: `201 Created`. Save its generated ID in the Tests tab:

```javascript
pm.environment.set("vehicleId", pm.response.json().id);
```

If the registration number is already present, use a different value or select an available vehicle with `GET {{baseUrl}}/vehicles`.

### 6. Create an open maintenance order

- Method: `POST`
- URL: `{{baseUrl}}/maintenance`
- Authorization: in the Authorization tab, choose **Bearer Token** and enter `{{token}}`.
- Body: **raw → JSON**

```json
  {
    "vehicleId": {{vehicleId}},
    "issue": "Routine inspection",/
    "status": "OPEN",
    "notes": "Created for the API demo"
  }
```

Expected response: `201 Created`. Save the generated order ID:

```javascript
pm.environment.set("maintenanceId", pm.response.json().id);
```

### 7. Confirm that maintenance blocks trip assignment

- Method: `POST`
- URL: `{{baseUrl}}/trips`
- Authorization: Bearer Token `{{token}}`
- Body: **raw → JSON**

```json
{
  "vehicleId": {{vehicleId}},
  "driverId": "DRV-101",
  "origin": "Bengaluru",
  "destination": "Chennai"
}
```

Expected response: `409 Conflict` because the vehicle has an open maintenance order.

### 8. Complete the maintenance order

- Method: `PATCH`
- URL: `{{baseUrl}}/maintenance/{{maintenanceId}}/status?status=COMPLETED&notes=Inspection%20complete`
- In Postman, paste the URL without Markdown backticks. Use `{{baseUrl}}/maintenance/{{maintenanceId}}/status?status=COMPLETED&notes=Inspection%20complete`. Select **Body → none**; `status` and `notes` are query parameters.
- Authorization: in the Authorization tab, set **Type** to `Bearer` and enter `{{token}}`. This write request requires an `ADMIN` token.

Expected response: `200 OK`, with the order status set to `COMPLETED`.

### 9. Assign a trip

Resend the `POST {{baseUrl}}/trips` request from step 7.

Expected response: `201 Created`, with trip status `ASSIGNED`. Save the returned trip ID:

```javascript
pm.environment.set("tripId", pm.response.json().id);
```

The vehicle is now marked `ON_TRIP`.

### 10. Update the trip lifecycle

Start the trip:

- Method: `PATCH`
- URL: `{{baseUrl}}/trips/{{tripId}}/status?status=IN_PROGRESS`
- In Postman, paste the URL without Markdown backticks: `{{baseUrl}}/trips/{{tripId}}/status?status=IN_PROGRESS`. Select **Body → none**; the status is a query parameter, not a JSON body.
- Authorization: in the Authorization tab, choose **Bearer Token** and enter `{{token}}`.

Expected response: `200 OK`, with status `IN_PROGRESS`.

Complete the trip by sending:

- Method: `PATCH`
- URL: `{{baseUrl}}/trips/{{tripId}}/status?status=COMPLETED`
- Authorization: select **Bearer Token** and enter `{{token}}`.
- Body: **none**.

Expected response: `200 OK`, with status `COMPLETED`; the vehicle returns to `AVAILABLE`.

### Useful read requests

All require the Bearer Token:

| Method | URL | Purpose |
|---|---|---|
| `GET` | `{{baseUrl}}/vehicles` | List vehicles |
| `GET` | `{{baseUrl}}/vehicles/{{vehicleId}}` | Get a vehicle |
| `GET` | `{{baseUrl}}/maintenance` | List maintenance orders |
| `GET` | `{{baseUrl}}/maintenance/vehicle/{{vehicleId}}/clear` | Check whether a vehicle has open maintenance |
| `GET` | `{{baseUrl}}/trips` | List trips |
| `GET` | `{{baseUrl}}/trips/{{tripId}}` | Get a trip |

## API route summary

| Route | Destination | Authentication |
|---|---|---|
| `POST /auth/register`, `POST /auth/login` | Auth Service | Public |
| `GET /auth/users`, `PATCH /auth/users/{id}/role`, `DELETE /auth/users/{id}` | Auth Service | `ADMIN` |
| `GET /vehicles/**` | Vehicle Service | `ADMIN`/`DISPATCHER`; `USER` can view available vehicles only |
| Vehicle create/update | Vehicle Service | `ADMIN` |
| `GET /maintenance/**` | Maintenance Service | `ADMIN` or `DISPATCHER` |
| Maintenance create/status update | Maintenance Service | `ADMIN` |
| `POST /trips/request`, user `GET /trips/**` | Trip Service | `USER` (own requests only) |
| `PATCH /trips/{id}/accept`, trip assignment/status | Trip Service | `ADMIN` or `DISPATCHER` |

The Gateway rejects missing or invalid JWTs on protected routes with `401 Unauthorized`. Business services also validate JWTs directly.

## Database notes

Database name: `logifleet_db`. The services create or update the `users`, `vehicle`, `trip`, and `maintenance` tables at startup. Vehicle, Trip, and Maintenance services may insert sample records when their tables are empty.

Existing accounts with the legacy `CUSTOMER` role retain customer vehicle and trip permissions; administrators can change them to `USER` in the Accounts panel.

The Trip table's lifecycle fields (`assigned_at`, `started_at`, and `completed_at`) are Java `LocalDateTime` values stored as MySQL date-time values. MySQL Workbench displays them in the format `YYYY-MM-DD HH:MM:SS.ffffff` (for example, `2026-09-13 11:39:51.099780`); the six digits after the decimal are fractional seconds. A `NULL` value means that lifecycle timestamp has not been set yet. The API serializes the same value as an ISO date-time string, typically with a `T` between date and time (for example, `2026-09-13T11:39:51.099780`).

The Maintenance table uses `DATE` values for `opened_on` and `completed_on`, so MySQL Workbench displays them as `YYYY-MM-DD` (for example, `2026-09-08`). A `NULL` `completed_on` means the maintenance order has not been completed. The API represents these fields as ISO date strings in the same `YYYY-MM-DD` format.

For local development, the four business services read the MySQL connection settings from `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` environment variables (the URL defaults to local MySQL on port `3306`). All five client services read the same signing key from `APP_JWT_SECRET`. The MySQL password and signing key must be set before starting the services. Never commit real passwords or production secrets.

## Verification checklist

1. All five client applications appear in Eureka.
2. Registration/login returns a token; a protected request without a token returns `401`.
3. An open maintenance order blocks trip assignment with `409`.
4. After completing maintenance, trip assignment succeeds and the vehicle becomes `ON_TRIP`.
5. Completing the trip sets its status to `COMPLETED` and the vehicle to `AVAILABLE`.
6. `.\mvnw.cmd clean verify` completes successfully.
