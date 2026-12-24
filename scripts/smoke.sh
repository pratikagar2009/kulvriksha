#!/usr/bin/env bash
# Builds the production image and checks it against a throwaway Postgres and S3-style storage. Needs Docker.
#   CPUS=0.1 bash scripts/smoke.sh    # try it at the size of Render's free plan
set -euo pipefail
cd "$(dirname "$0")/.."

IMAGE=kulvriksha-smoke
RUN="kulvriksha-smoke-$$"
PORT="${SMOKE_PORT:-18081}"
BASE="http://localhost:$PORT"
TMP=$(mktemp -d)
cleanup() {
  docker rm -f "$RUN-app" "$RUN-db" "$RUN-s3" >/dev/null 2>&1 || true
  docker network rm "$RUN" >/dev/null 2>&1 || true
  rm -rf "$TMP"
}
trap cleanup EXIT
fail() { echo "FAIL: $1"; docker logs "$RUN-app" 2>&1 | tail -40; exit 1; }
pass() { echo "ok: $1"; }

docker network create "$RUN" >/dev/null
docker run -d --name "$RUN-db" --network "$RUN" -e POSTGRES_USER=app -e POSTGRES_PASSWORD=app -e POSTGRES_DB=app postgres:16-alpine >/dev/null
# SeaweedFS stands in for the photo storage service; it checks keys and signatures like the real ones.
docker run -d --name "$RUN-s3" --network "$RUN" --entrypoint sh chrislusf/seaweedfs:latest -c '
  echo "{\"identities\":[{\"name\":\"smoke\",\"credentials\":[{\"accessKey\":\"smoke\",\"secretKey\":\"smoke-secret\"}],\"actions\":[\"Admin\",\"Read\",\"Write\",\"List\"]}]}" > /tmp/s3.json
  exec weed server -dir=/data -ip=127.0.0.1 -ip.bind=0.0.0.0 -s3 -s3.port=9000 -s3.config=/tmp/s3.json -master.volumeSizeLimitMB=64' >/dev/null
docker build -q -t "$IMAGE" . >/dev/null
pass "image built"
for _ in $(seq 1 30); do docker exec "$RUN-db" pg_isready -h localhost -U app >/dev/null 2>&1 && break; sleep 1; done
bucket=no
for _ in $(seq 1 30); do
  docker exec "$RUN-s3" sh -c 'echo "s3.bucket.create -name photos" | weed shell >/dev/null 2>&1; echo "s3.bucket.list" | weed shell 2>/dev/null' | grep -q photos && { bucket=yes; break; }
  sleep 1
done
[ "$bucket" = yes ] || { docker logs "$RUN-s3" 2>&1 | tail -20; echo "FAIL: test storage did not start"; exit 1; }

if docker run --rm "$IMAGE" >"$TMP/refused" 2>&1; then fail "started without any settings"; fi
grep -q 'APP_JWT_SECRET is not set' "$TMP/refused" || { tail -20 "$TMP/refused"; fail "should name the missing settings"; }
pass "refuses to start without real secrets"

# Same settings as Render, plus phone sign-in with codes in the log: a script cannot click through Google.
start() {
  docker rm -f "$RUN-app" >/dev/null 2>&1 || true
  docker run -d --name "$RUN-app" --network "$RUN" --memory 512m --cpus "${CPUS:-1}" -p "$PORT:10000" -e PORT=10000 \
    -e "DB_URL=jdbc:postgresql://$RUN-db:5432/app" -e DB_USER=app -e DB_PASSWORD=app \
    -e APP_JWT_SECRET=smoke-jwt-0123456789-0123456789-0123456789 -e APP_OTP_PEPPER=smoke-pepper-0123456789-0123456789-0123456789 \
    -e GOOGLE_CLIENT_ID=smoke.apps.googleusercontent.com -e APP_ADMIN_EMAILS=smoke@example.com \
    -e APP_ADMIN_PHONES=+919000000001 -e APP_SMS_PROVIDER=console \
    -e "S3_ENDPOINT=http://$RUN-s3:9000" -e S3_REGION=us-east-1 -e S3_BUCKET=photos \
    -e S3_ACCESS_KEY_ID=smoke -e S3_SECRET_ACCESS_KEY=smoke-secret "$IMAGE" >/dev/null
  local t0=$SECONDS
  until curl -fsS "$BASE/actuator/health/liveness" >/dev/null 2>&1; do
    [ "$(docker inspect -f '{{.State.Running}}' "$RUN-app")" = true ] || fail "app stopped during startup"
    [ $((SECONDS - t0)) -lt 300 ] || fail "app did not start in 300s"
    sleep 1
  done
  pass "started in $((SECONDS - t0))s"
}
status() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
post() { curl -sS -X POST -H 'Content-Type: application/json' "$@"; }

start
for path in / /login /admin; do curl -fsS "$BASE$path" | grep -q 'id="root"' || fail "$path is not the web app"; done
asset=$(curl -fsS "$BASE/" | grep -oE '/assets/[^"]+\.js' | head -1)
[ "$(status "$BASE$asset")" = 200 ] || fail "script $asset"
[ "$(status "$BASE/assets/nope.js")" = 404 ] || fail "missing asset should be 404"
[ "$(status "$BASE/api/tree")" = 401 ] || fail "the tree should need a login"
curl -sI "$BASE/" | grep -qi '^content-security-policy' || fail "security headers missing"
pass "web app, routes and headers"

curl -fsS "$BASE/api/auth/config" | grep -q 'smoke.apps.googleusercontent.com' || fail "login page needs the Google client id"
[ "$(status -X POST -H 'Content-Type: application/json' -d '{"credential":"a.b.c"}' "$BASE/api/auth/google")" = 401 ] || fail "a fake Google token should be refused"
pass "Google sign-in on, fake tokens refused"

reply=$(post -d '{"phone":"+919000000001"}' "$BASE/api/auth/otp/request")
echo "$reply" | grep -q '"sent":true' || fail "could not request a code: $reply"
echo "$reply" | grep -q devCode && fail "the code must never be sent to the browser"
code=$(docker logs "$RUN-app" 2>&1 | grep -oE 'OTP for .* is [0-9]{6}' | tail -1 | grep -oE '[0-9]{6}$')
post -D "$TMP/headers" -o /dev/null -d "{\"phone\":\"+919000000001\",\"code\":\"$code\"}" "$BASE/api/auth/otp/verify"
grep -i '^set-cookie' "$TMP/headers" | grep -q 'Secure' || fail "session cookie should be Secure"
cookie=$(grep -i '^set-cookie: KV_SESSION' "$TMP/headers" | sed -E 's/^[^:]+: ([^;]+);.*/\1/')
me=$(post -H "Cookie: $cookie" -d '{"firstName":"Smoke","gender":"MALE","startFresh":false}' "$BASE/api/me/onboard")
person=$(echo "$me" | sed -E 's/.*"person":\{"id":([0-9]+).*/\1/')
pass "phone login; code stays on the server"

printf '\211PNG\r\n\032\n0123456789abcdef' > "$TMP/photo.png"
photo=$(curl -sS -H "Cookie: $cookie" -F "file=@$TMP/photo.png" "$BASE/api/persons/$person/photos?visibility=FAMILY" | sed -E 's/.*"id":([0-9]+),"personId".*/\1/')
start # a brand-new container, like Render after a restart or sleep
curl -fsS -H "Cookie: $cookie" "$BASE/api/photos/$photo/file" -o "$TMP/back.png" || fail "photo was lost after a restart"
cmp "$TMP/photo.png" "$TMP/back.png" || fail "photo came back different"
[ "$(status "$BASE/api/photos/$photo/file")" = 401 ] || fail "photo should need a login"
[ "$(status -X DELETE -H "Cookie: $cookie" "$BASE/api/photos/$photo")" = 204 ] || fail "could not delete the photo"
pass "photo survives a restart and stays private"
echo "memory: $(docker stats --no-stream --format '{{.MemUsage}}' "$RUN-app")"
echo "All smoke checks passed."
