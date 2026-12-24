# Going live on Render + Neon

```
git push main ──► GitHub Actions (tests + production image check) ──► Render builds and deploys
relatives ──HTTPS──► Render: one container (web app + API) ──► Neon: Postgres
                                                           └─► Backblaze B2: photos (private bucket)
```

This costs ₹0 on free plans. The only optional cost is a domain.

**Free-plan trade-off:** Render puts the app to sleep after 15 minutes without visitors. The next visitor then waits for it
to start: about 1 min 45 s in our test at the free plan's CPU size. Upgrade the Render plan if that bothers people; nothing
else has to change.

## 1. Database: Neon

1. Create a project on [neon.com](https://neon.com), in the Singapore region (close to Render's).
2. Copy the connection string, `postgresql://USER:PASSWORD@HOST/DATABASE?sslmode=require`, and split it:

| Setting | Value |
|---|---|
| `DB_URL` | `jdbc:postgresql://HOST/DATABASE?sslmode=require` (note `jdbc:` in front, no user or password inside) |
| `DB_USER` | `USER` |
| `DB_PASSWORD` | `PASSWORD` |

Use the direct host, not the one containing `-pooler`. Tables are created on first start.

## 2. Photos: Backblaze B2

The first 10 GB are free. Any S3-compatible service works (Cloudflare R2, AWS S3); only these values change.

1. Create a [B2](https://www.backblaze.com/cloud-storage) bucket and set it to **Private**.
2. Create an **application key** limited to that bucket, with read and write access.

| Setting | Value |
|---|---|
| `S3_ENDPOINT` | `https://` + the endpoint shown on the bucket, e.g. `https://s3.us-west-004.backblazeb2.com` |
| `S3_REGION` | the middle part of that address, e.g. `us-west-004` |
| `S3_BUCKET` | the bucket name |
| `S3_ACCESS_KEY_ID` | the key's `keyID` |
| `S3_SECRET_ACCESS_KEY` | the key's `applicationKey` (shown once) |

Photos are only ever served through the app, which checks who may see each one.

## 3. Sign-in: Google

Google sign-in is free. In [Google Cloud Console](https://console.cloud.google.com):

1. Create a project called `Kulvriksha`.
2. Under **Google Auth Platform**, set up the app: name, your support email, audience **External**. Only the basic scopes
   (email, profile, openid) are needed.
3. Under **Clients**, create an **OAuth client ID** of type **Web application**.
4. Under **Authorised JavaScript origins**, add `https://<name>.onrender.com` (Render shows the exact address after step 4).
   For local testing also add `http://localhost` and `http://localhost:3000`. No redirect URI is needed.
5. **Publish** the app (Audience → Publish). While it is in "Testing", only accounts you list as test users can sign in.

Copy the client ID, which ends in `.apps.googleusercontent.com`. It is not a secret. The client *secret* is not used.

## 4. App: Render

1. Push the code to GitHub.
2. On [render.com](https://render.com): **New → Blueprint**, and pick the repository. It reads `render.yaml`.
3. Fill in the values from steps 1 to 3, plus:
   * `GOOGLE_CLIENT_ID`: from step 3.
   * `APP_ADMIN_EMAILS`: your own Google email. It becomes ADMIN when you sign in.
4. Make sure the site's final address is in the Google client's authorised origins (step 3.4).

Render generates `APP_JWT_SECRET` itself. If any setting is missing or still a placeholder, the app refuses to start and the
Render log lists exactly which ones.

After this, every push to `main` deploys once CI is green. To undo a bad deploy, use **Rollback** in the Render dashboard.

**Inviting relatives:** add their **Google email** on their card and send them the link. They sign in with that account, type
the name the family uses, and land in the tree. The email must be the exact one on their Google account.

## 5. Domain (optional)

The site works at `https://<name>.onrender.com`. For your own domain, buy it, add it in Render → **Settings → Custom
Domains**, and create the DNS records Render shows. HTTPS is automatic. Add the new address to the Google client's
authorised origins too, or sign-in will stop working there.

## 6. Backups

Neon's free plan keeps only a short history, so take your own copy now and then (keep the file private):

```bash
docker run --rm -e PGPASSWORD='DB_PASSWORD' postgres:18-alpine pg_dump -Fc -h HOST -U USER DATABASE > kulvriksha.dump
```

Photos are in B2 and are not part of this file.

## Before inviting people outside the family

You hold personal data about people who may not have signed up. Add a short privacy page: what is stored, who sees it, and
how to ask for deletion. India's DPDP Act may apply once this goes beyond personal or domestic use.

## Phone sign-in (optional, off by default)

The phone + OTP login is still in the app. To switch it on next to Google, set these in Render → **Environment**:

* `APP_OTP_PEPPER`: a random value from `openssl rand -base64 48`
* `APP_SMS_PROVIDER=msg91` with `MSG91_AUTH_KEY` and `MSG91_TEMPLATE_ID` (the template variable must be named `otp`), or
  `APP_SMS_PROVIDER=twilio` with `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN` and `TWILIO_FROM`

SMS is paid, and Indian numbers need DLT sender registration first
([documents](https://msg91.com/help/dlt-registration-in-india/step-by-step-guide-to-implement-dlt-in-sms/required-documents---dlt-registration)).
A Google account and a phone number are separate logins: someone who has joined with Google keeps using Google.
