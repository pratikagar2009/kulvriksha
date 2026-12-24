# कुलवृक्ष · Kulvriksha

A private family-lineage website. Log in with your phone number (OTP), and your whole family tree appears with **you at the
centre**. Relatives you add with a phone number can log in and see the same tree centred on themselves. Trees built by
different relatives join through approved link requests.

* **Frontend:** React 19 + TypeScript + Vite, React Flow canvas (drag, zoom, minimap), Hindi kinship labels
* **Backend:** Java 21, Spring Boot 3.5, Maven, Spring Security (JWT in an httpOnly cookie), Flyway
* **Database:** PostgreSQL 16
* **Deploy:** Docker Compose + Caddy (auto-HTTPS), CI/CD with GitHub Actions → GHCR → your server

Docs: [Plan](docs/PLAN.md) · [UI demo](docs/ui-demo.html) · [Deployment / go-live](docs/DEPLOYMENT.md)

## Run everything locally (Docker)

```bash
docker compose up -d --build
```

Open http://localhost:3000 and log in with **98765 43210**. In dev mode the OTP is shown on screen. You'll see the seeded
Agarwal family. Other seeded numbers you can use to test the "claim your profile" flow:
Priya `98765 43211` and Piyush `98765 43212` (enter the matching first name at onboarding).

To reset all data:

```bash
docker compose down -v
```

## Develop with hot reload

```bash
docker compose up -d db
```

```bash
cd backend && APP_OTP_DEV_MODE=true APP_SEED_DEMO=true APP_ADMIN_PHONES=+919876543210 ./mvnw spring-boot:run
```

```bash
cd frontend && npm install && npm run dev
```

The frontend runs on http://localhost:5173 and proxies `/api` to the backend on port 8080.

## Tests

```bash
cd backend && ./mvnw verify
```

```bash
cd frontend && npm test
```

The backend tests use Testcontainers, so Docker must be running. They cover OTP login and lockout, onboarding and profile
claiming, permissions, cross-tree link requests, and photo visibility.

## Roles and permissions

| Role | Can do |
|---|---|
| ADMIN | Everything, plus the admin console (users, roles, grants, merge duplicates, audit log) |
| EDITOR | Edit anyone in their family who hasn't claimed their own profile |
| MEMBER | Edit themselves, people they added, and people they've been granted |
| VIEWER | Read-only |

* A member who has logged in **owns their own profile**.
* Each photo's **uploader** decides who sees it: Family, Selected relatives, or Only me.
* Adding someone whose phone number already exists in **another** family sends a **link request**. The trees only join once
  that person's profile owner approves.
