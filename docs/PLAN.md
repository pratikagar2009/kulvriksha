# कुलवृक्ष · Kulvriksha — End-to-end Plan

> A private family-lineage platform. You log in, you sit at the centre of your family tree,
> and every branch a relative adds — even from their own account — grows the same living tree.

---

## 1. Name recommendation

| Name | Meaning | Verdict |
|---|---|---|
| **Kulvriksha (कुलवृक्ष)** | *Kul* = clan/lineage, *Vriksha* = tree. Literally "family tree". | **Recommended.** Says exactly what the product is, gives you a built-in logo (a banyan/tree), and is uncommon as a brand, so you can own it. |
| Vansaj (वंशज) | "Descendant" | Short and catchy, but it points to *one* person rather than the whole family. |
| Dharohar (धरोहर) | "Heritage" | Beautiful word, but widely used by museums, NGOs and handicraft brands, so harder to rank on search and to trademark. |

Tagline idea: **"कुलवृक्ष — जड़ों से जुड़ें"** (*Connect with your roots*).

If you ever want a second option, **Vanshavali (वंशावली)** is the traditional word for the genealogy registers the
Haridwar/Pushkar *pandas* keep, so it carries a lot of cultural weight. Check `.com` / `.in` availability before you decide.

---

## 2. Tech choices

| Layer | Choice | Why |
|---|---|---|
| Frontend | React 19 + TypeScript + Vite | Fast dev server, typed API layer |
| Tree canvas | **React Flow (@xyflow/react) + dagre layout** | Infinite pan/zoom/drag canvas, minimap, fit-to-screen; dagre gives a clean generational layout |
| Data fetching | TanStack Query | Caching, invalidation after edits |
| Backend | Java 21, Spring Boot 3.5, Maven | Requested |
| Security | Spring Security + OAuth2 Resource Server (JWT, HS256) in an **httpOnly, Secure, SameSite=Strict cookie** | No token in JS memory (XSS-safe), images load through the same cookie |
| Database | **PostgreSQL 16** | See §3 |
| Migrations | Flyway | Repeatable, versioned schema |
| Phone parsing | Google libphonenumber | E.164 normalisation (+91 default) |
| SMS | Pluggable `SmsSender`: `console` (dev), `msg91` (India, cheapest), `twilio` (global) | Switch with one env var |
| Photo storage | Private S3-compatible bucket (local disk in development) behind an authorised download endpoint | Photos are never publicly addressable |
| Hosting | Render (one container: web app + API) + Neon Postgres | Free plans, automatic HTTPS |
| CI/CD | GitHub Actions; Render deploys main once checks pass | Simple, cheap, reproducible |

### Fonts
* UI: `Optima, "Optima Nova", Candara, "Segoe UI", "Noto Sans", sans-serif` (Optima ships on macOS/iOS; Candara is the closest Windows humanist sans).
* Title "कुलवृक्ष": **Tiro Devanagari Hindi** (Google Fonts), with `Noto Serif Devanagari` / `serif` as fallback.

### Colours
* Male: **teal** `#0F9D9A` · Female: **coral** `#FF7F6E` · Other or unknown: slate `#7A869A`
* Deceased: a "स्व." prefix on the name, and nothing else. Living people carry no mark.

---

## 3. Why PostgreSQL (vs a graph DB)

A family tree is a graph, so Neo4j sounds tempting. But:
* Family graphs are small (hundreds to a few thousand nodes per connected family). A recursive CTE or a BFS over an indexed
  `relationship` table answers "give me my whole connected family" in milliseconds.
* We need strong relational integrity for users, OTPs, permissions, photos and audit logs. Postgres does all of it in one
  ACID store, with `jsonb` for free-form "specs".
* It's cheaper and easier to host, back up (`pg_dump`) and run on any VPS or managed service (Neon, Supabase, RDS).

---

## 4. Domain model

```
app_user ──(0..1)── person ──< relationship >── person
   │                  │  type = PARENT (from=parent,to=child) | SPOUSE
   │                  ├──< photo ──< photo_access (person ids allowed)
   │                  └──< person_grant (user may edit person)
   ├──< link_request (cross-tree linking, needs approval)
   ├──< otp_code
   └──< audit_log
```

**person**: first/last name, gender, living (nullable = unknown), birth/death date, phone (unique, optional),
profession, education/school, hobbies, city, bio, `details jsonb` (any extra key/value "specs"), created_by.

Siblings are derived: same parents. Adding a sibling without known parents creates an "Unknown parent" placeholder
that can be renamed later.

---

## 5. Visualising the chain: ego-centred generational tree

Rather than a plain top-down org chart:
* **You are centred and highlighted** when you log in. Ancestors sit above, descendants below, spouses beside each other
  and joined by a straight line with a small ❤ that children hang from. This is the classic genealogy layout, and it stays
  readable when two family trees merge.
* Cards show the name and years only. Relationship labels (Papa, Chacha…) were tried and removed as unnecessary.
* An infinite canvas you can drag, pinch or scroll to zoom, with a minimap, **Fit all** and **Centre on me** buttons, and
  search that flies to any person.
* Click a card to open the person panel: specs, photos (filtered by permission), quick "Add father / mother / spouse /
  son / daughter / brother / sister", and "View as centre" to re-root the tree on that person.

---

## 6. Authentication

**Google sign-in is the live login.** The browser gets a signed ID token from Google's button and posts it to
`POST /api/auth/google`; the server checks the signature, audience, issuer, expiry and that the email is verified. Members are
identified by Google's permanent account id. Relatives are matched to a person in the tree by that email, then by name.
Emails in `APP_ADMIN_EMAILS` become `ADMIN`.

Phone + OTP, described below, is kept but switched off (`APP_SMS_PROVIDER=none`) because SMS costs money and needs DLT
registration.


1. `POST /api/auth/otp/request {phone}`: normalise to E.164; rate limits: 1 per 30 s, 5 per hour per phone, 20 per hour per IP.
   A 6-digit `SecureRandom` code is stored **HMAC-SHA256 hashed**, valid 5 min, max 5 attempts.
2. `POST /api/auth/otp/verify {phone, code}`: constant-time compare. Creates the `app_user` if new and sets a JWT cookie.
3. `/api/me` returns `{user, person|null, pendingProfile:boolean}`.
4. **Onboarding** (only if no person is linked yet): enter name and gender.
   * If someone already added this phone number to a tree **and the name matches**, the user *claims* that person and lands
     in the existing tree, centred on themselves.
   * If the name doesn't match, they're told so and can retry with the name the family used, or start fresh.
   * With no match, they start a fresh tree with only themselves.
5. Phones listed in `APP_ADMIN_PHONES` become `ADMIN` on login (bootstrap your own account).

The `dev` profile shows the OTP on screen, so you can test without SMS. **Never enable it in production.**

---

## 7. Authorisation: RBAC + ABAC

**Roles (RBAC)**: `ADMIN` › `EDITOR` › `MEMBER` › `VIEWER`

| Action | Rule (ABAC attributes in brackets) |
|---|---|
| View a person or tree | ADMIN, or the person is in **your connected family** (graph reachability) |
| Edit a person | ADMIN · **you are that person** · **you created them** and nobody has claimed them yet · you have an explicit **grant** for them · EDITOR within your connected family *unless the person has claimed their own profile* |
| Add a relative to X | You can edit X, and your role is not VIEWER |
| Link to someone outside your family (email or phone match) | Creates a **link request**. Only the target's owner (claimed user, creator or grantee) or an ADMIN can approve it. This stops strangers attaching themselves to your family just because they know an email or phone number. |
| Delete a person | ADMIN, or the creator while the person is unclaimed |
| See a photo | The uploader always · `FAMILY`: anyone who can view the person · `SELECTED`: only the chosen relatives · `ONLY_ME`: the uploader alone |
| Add a photo | Yourself or anyone you can edit, except VIEWER. Up to 5 per member on each person's card; delete one to add another |
| Delete a photo | Uploader or ADMIN |
| Profile picture | One per person, separate from the 5. Set by whoever can add photos there; seen by everyone who can view the person |
| Admin console | ADMIN: users and roles, activate/deactivate, edit grants, all people, merge duplicate people, link requests, audit log |

---

## 8. Cross-account linking: how separate trees merge

* All people live in **one global graph**. "Your tree" is your connected component.
* Your cousin builds their side from their own account. When they add a relative **with an email or phone number already in the
  system** (say, yours), the backend doesn't create a duplicate: it raises a **link request**. Once you approve it, the
  relationship edge is created, both components join, and both of you see the combined tree. Adding the email to an existing
  card asks the same question ("is it the same person?"), and approval merges the two cards.
* Admins can also **merge duplicates** (two records for the same grandfather): all relationships, photos and grants move to
  the surviving record.

---

## 9. API surface (all under `/api`)

```
GET    /auth/config                POST /auth/google
POST   /auth/otp/request            POST /auth/otp/verify        POST /auth/logout
GET    /me                          POST /me/onboard
GET    /tree?root={personId}        (nodes + edges of the connected family, relation-ready)
GET    /persons/{id}                PUT  /persons/{id}           DELETE /persons/{id}
POST   /persons/{id}/relatives      {relation: PARENT|CHILD|SPOUSE|SIBLING, person:{...}, otherParentId?}
DELETE /relationships/{id}
GET    /persons/search?q=
GET    /persons/{id}/photos         POST /persons/{id}/photos (multipart)
GET    /persons/{id}/avatar         POST /persons/{id}/avatar (multipart)   DELETE /persons/{id}/avatar
GET    /photos/{id}/file            PUT  /photos/{id}            DELETE /photos/{id}
GET    /link-requests               POST /link-requests/{id}/approve|reject
GET    /admin/users                 PUT  /admin/users/{id}       (role, active)
GET    /admin/grants                POST /admin/grants           DELETE /admin/grants/{personId}/{userId}
GET    /admin/persons?q=            POST /admin/persons/merge {keepId, mergeId}
GET    /admin/audit
```

**Rate limits** (HTTP 429 with `Retry-After`): sign-in 60 a minute per network address; then per member: uploads 30 per 10
minutes, adding or editing people 100 per 10 minutes, pictures 1,500 a minute, everything else 300 a minute. Counts are kept
in memory, so move them to a shared store before running more than one instance.

---

## 10. Repository layout

```
kulvriksha/
├── backend/        Spring Boot (Maven, Java 21)
├── frontend/       React + TS (Vite)
├── Dockerfile      one production image: web app + API
├── render.yaml     Render blueprint
├── scripts/        smoke.sh, checks the production image
├── docs/           PLAN.md, ui-demo.html, DEPLOYMENT.md
├── docker-compose.yml          local full stack
└── .github/workflows/          ci.yml
```

---

## 11. Delivery phases

1. **Plan** (this doc) → 2. **UI demo** (`docs/ui-demo.html`, mock data) → 3. **Backend** → 4. **Frontend** →
5. **Docker + CI/CD** → 6. **Local end-to-end verification** → 7. **Go-live**: Render, Neon, photo storage, Google sign-in, domain, backups.

## 12. Future ideas
WhatsApp OTP · invite links · birthday and *shraddh/barsi* reminders · GEDCOM import/export · printable poster of the tree ·
Hindi UI toggle · photo thumbnails · family timeline and stories.
