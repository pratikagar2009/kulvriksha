# कुलवृक्ष · Kulvriksha

A private family-lineage website. Sign in with Google, and your whole family tree appears with **you at the
centre**. Relatives you add with a Google email can log in and see the same tree centred on themselves. Trees built by
different relatives join through approved link requests.

* **Frontend:** React 19 + TypeScript + Vite, React Flow canvas (drag, zoom, minimap)
* **Backend:** Java 21, Spring Boot 3.5, Maven, Spring Security (JWT in an httpOnly cookie), Flyway
* **Database:** PostgreSQL 16
* **Deploy:** one Docker image on Render, Postgres on Neon, photos in S3-compatible storage; GitHub Actions for CI

Docs: [Plan](docs/PLAN.md) · [UI demo](docs/ui-demo.html) · [Deployment / go-live](docs/DEPLOYMENT.md)

## Run everything locally (Docker)

```bash
docker compose up -d --build
```

Open http://localhost:3000 and log in with **98765 43210**. Locally, phone login is on and the code is shown on
screen, so you don't need a Google setup. Online, sign-in is Google only. You'll see the seeded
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
cd backend && SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

```bash
cd frontend && npm install && npm run dev
```

Without the `dev` profile the app uses production rules and refuses to start until every real secret is set.

The frontend runs on http://localhost:5173 and proxies `/api` to the backend on port 8080.

## Tests

```bash
cd backend && ./mvnw verify
```

```bash
cd frontend && npm test
```

```bash
bash scripts/smoke.sh
```

The last one builds the production image and checks login, photos and startup rules against real Postgres and S3-style
storage. The backend tests use Testcontainers, so Docker must be running. They cover Google sign-in, OTP login and lockout, onboarding and profile
claiming, permissions, cross-tree link requests, and photo visibility.

## Roles and permissions

| Role | Can do |
|---|---|
| ADMIN | Everything, plus the admin console (users, roles, grants, merge duplicates, audit log) |
| EDITOR | Edit anyone in their family who hasn't claimed their own profile |
| MEMBER | Edit themselves, people they added, and people they've been granted |
| VIEWER | Read-only |

* A member who has logged in **owns their own profile**.
* Each photo's **uploader** decides who sees it: Family, Selected relatives, or Only me. Each member can keep up to 5 photos on each person's card.
* Each person can have one **profile picture**, shown on the tree to the whole family.
* Adding someone whose email or phone number already exists in **another** family sends a **link request**. The trees only join once
  that person's profile owner approves.
