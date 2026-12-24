# Going live: GitHub → CI/CD → server → domain → real users

The setup this guide builds:

```
 git push main ──► GitHub Actions ──► CI (tests) ──► build 2 Docker images ──► push to GHCR
                                                                   │
                                                     SSH to your server
                                                                   ▼
   users ──HTTPS──► Caddy (auto TLS) ──► frontend (nginx + React) ──/api──► backend (Spring Boot) ──► Postgres
                                                                                   └─► /data/uploads (photos)
                                                         nightly pg_dump ─► /opt/kulvriksha/backups
```

Budget: about **₹500–₹900 a month** (server) plus **₹800–₹1,200 a year** (domain) plus SMS at roughly ₹0.15–0.25 per OTP in India.

---

## 1. Put the code on GitHub

1. Create a **private** repository on github.com, for example `kulvriksha`. Don't add a README; this repo already has one.
2. From the project folder, connect it and push (replace `YOUR_USER`):

```bash
git add -A && git commit -m "Kulvriksha: initial version"
```

```bash
git branch -M main && git remote add origin git@github.com:YOUR_USER/kulvriksha.git && git push -u origin main
```

The **Deploy** workflow will run and fail at the *deploy* step. That's expected until steps 2–5 are done. The CI and image jobs
should already pass.

---

## 2. Buy the domain

* **Recommended registrar:** Cloudflare Registrar (sells at cost and includes free DNS). Namecheap and GoDaddy also work.
* Check `kulvriksha.com`, `kulvriksha.in`, `kulvriksha.app` and `kulvriksha.family`. A `.com` plus a matching `.in` that
  redirects to it is ideal for India.
* The rest of this guide uses `kulvriksha.com`; swap in your own domain.

---

## 3. Rent a server

Most of your family is in India, so pick a server close to them:

| Provider | Plan | Region | Approx. cost |
|---|---|---|---|
| **DigitalOcean** | Basic Droplet, 2 GB / 1 vCPU | Bangalore (BLR1) | $12/mo |
| **AWS Lightsail** | 2 GB | Mumbai (ap-south-1) | $10/mo |
| Hetzner | CX22, 4 GB / 2 vCPU | Singapore / EU | about €5/mo (cheapest, a bit further away) |

Choose **Ubuntu 24.04 LTS** and add your SSH key when you create it. 2 GB of RAM is enough to run Postgres, Spring Boot and
nginx comfortably for a family-sized app.

### One-time server setup (run as root over SSH)

```bash
ssh root@YOUR_SERVER_IP
```

```bash
apt update && apt -y upgrade && curl -fsSL https://get.docker.com | sh
```

```bash
adduser --disabled-password --gecos "" deploy && usermod -aG docker deploy && mkdir -p /opt/kulvriksha/backups && chown -R deploy:deploy /opt/kulvriksha
```

```bash
ufw allow OpenSSH && ufw allow 80 && ufw allow 443 && ufw --force enable
```

Create the **deploy key** that GitHub Actions will use. Run this on your Mac:

```bash
ssh-keygen -t ed25519 -C "github-deploy" -f ~/.ssh/kulvriksha_deploy -N ""
```

```bash
ssh-copy-id -i ~/.ssh/kulvriksha_deploy.pub deploy@YOUR_SERVER_IP
```

### Production secrets on the server

```bash
ssh deploy@YOUR_SERVER_IP
```

Then create `/opt/kulvriksha/.env` from [`deploy/.env.example`](../deploy/.env.example). Generate every secret freshly:

```bash
openssl rand -base64 48
```

Key values:

* `DOMAIN=kulvriksha.com`
* `IMAGE_PREFIX=ghcr.io/YOUR_USER/kulvriksha` (lowercase)
* `POSTGRES_PASSWORD`, `APP_JWT_SECRET`, `APP_OTP_PEPPER`: three different random strings
* `APP_ADMIN_PHONES=+91XXXXXXXXXX`: **your** number. You become ADMIN on first login.
* `APP_SMS_PROVIDER=msg91` (see step 6). You can start with `console` and read codes from `docker compose logs backend`
  while you test privately.
* `APP_SEED_DEMO=false`, so real users start with real data.

```bash
chmod 600 /opt/kulvriksha/.env
```

---

## 4. Point the domain at the server (DNS)

At your DNS provider (Cloudflare, if you bought the domain there):

| Type | Name | Value | Proxy |
|---|---|---|---|
| A | `@` | YOUR_SERVER_IP | DNS only (grey cloud) |
| CNAME | `www` | `kulvriksha.com` | DNS only (grey cloud) |

Keep the proxy **off** at first so Caddy can get its Let's Encrypt certificate. You can turn the orange cloud on later with
SSL mode **Full (strict)** if you want Cloudflare's CDN and DDoS protection.

Check it with `dig +short kulvriksha.com`. It should print your server's IP, which can take anywhere from a few minutes to an hour.

---

## 5. Connect GitHub Actions to the server

On GitHub, go to **Settings → Environments → New environment → `production`**.

**Environment secrets:**

| Name | Value |
|---|---|
| `VPS_HOST` | your server IP |
| `VPS_USER` | `deploy` |
| `VPS_SSH_KEY` | full contents of `~/.ssh/kulvriksha_deploy` (the **private** key) |

**Environment variable** (Variables tab): `DOMAIN` = `kulvriksha.com`

Optional: add yourself as a **required reviewer** on the `production` environment so every deploy waits for your approval.

Now re-run the failed **Deploy** workflow, or push any commit to `main`. It will:

1. run backend tests (with a real Postgres in Testcontainers) and frontend tests and build,
2. build and push `…-backend` and `…-frontend` images to GHCR, tagged with the commit SHA,
3. copy the compose file and Caddyfile to `/opt/kulvriksha`, pull the images and restart,
4. smoke-test `https://kulvriksha.com`.

Caddy gets the HTTPS certificate automatically on first start (you can watch it with `docker compose logs caddy`).

**Rollback:** set `IMAGE_TAG=<older commit sha>` in `/opt/kulvriksha/.env`, then run `docker compose up -d`.

---

## 6. Real SMS for OTP (India)

Indian telecom rules (TRAI **DLT**) require every business SMS to come from a registered sender with a pre-approved template.
Plan for **3–7 working days** to get this set up.

1. **Register on a DLT portal** as a *Principal Entity* (Jio TrueConnect, Vilpower or Airtel). You'll need a PAN and some form
   of business proof; individuals can often register as proprietors. There is a one-time fee of about ₹5,900.
2. Register a **Header** (sender ID, 6 letters), for example `KULVRK`.
3. Register a **Content Template** (category *Service Implicit*). For example:
   `{#var#} is your Kulvriksha login code. It is valid for 5 minutes. Do not share it with anyone. - Kulvriksha`
4. Create a **MSG91** account, add the DLT entity ID, header and template, and create an OTP *Flow* that uses the variable `otp`.
5. Put these in `.env`: `APP_SMS_PROVIDER=msg91`, `MSG91_AUTH_KEY`, `MSG91_TEMPLATE_ID`. Then run
   `docker compose up -d backend`.

*Family abroad?* Twilio (`APP_SMS_PROVIDER=twilio`) works worldwide. For Indian numbers it still needs DLT registration.

---

## 7. First real login

1. Open `https://kulvriksha.com`, log in with your number and complete onboarding. You become **ADMIN**.
2. Build the first branches: parents, siblings, uncles and aunts. Add **mobile numbers** for anyone who should be able to log in.
3. Tell relatives to log in with that number. When the name matches, they land in the same tree with themselves at the centre.
4. In **Admin → Users & roles**, promote one trusted person per branch to **EDITOR**. Use **Edit permissions** for one-off
   grants, for example letting a cousin manage their late grandfather's profile.

---

## 8. Running it day to day

| Task | How |
|---|---|
| Logs | `cd /opt/kulvriksha && docker compose logs -f backend` |
| Backups | Nightly `pg_dump` to `/opt/kulvriksha/backups` (14 days kept). **Also copy them off the server**, for example with a weekly `rclone copy backups b2:kulvriksha-backups`, plus the `uploads` volume (`docker run --rm -v kulvriksha_uploads:/u -v $PWD:/b alpine tar czf /b/uploads.tgz /u`). |
| Restore | `docker compose exec -T db pg_restore -U kulvriksha -d kulvriksha --clean < backups/kulvriksha-YYYY-MM-DD.dump` |
| Uptime alerts | Free UptimeRobot or Better Stack monitor on `https://kulvriksha.com` |
| OS updates | `apt update && apt upgrade` monthly; enable `unattended-upgrades` |
| Server snapshot | Turn on the provider's weekly snapshots (about 20% of the server price) |

## 9. Before you invite people outside your family

* **Privacy:** you hold personal data about family members, including people who haven't signed up. Add a short privacy page:
  what you store, who can see it, and how to ask for deletion. India's DPDP Act 2023 applies once this is more than a
  personal or domestic project.
* Keep `APP_OTP_DEV_MODE=false` (the production compose file enforces this).
* Make sure the GHCR packages stay **private** (the default), and the repository too.
* As the number of photos grows, move them to S3 or Cloudflare R2 (the backend has a single `StorageService` to swap out).
