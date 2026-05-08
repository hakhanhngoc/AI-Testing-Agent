#!/bin/bash
# A1 smoke — verify cookie-only auth + SSE.
#
# Pre-req: backend running on :8080 with seed admin loaded
# (NOVA_SEED_ADMIN_EMAIL=admin@nova.local, default password admin1234).
# Usage: bash .smoke/smoke_a1_auth.sh
set -u

BASE="${BASE:-http://localhost:8080}"
EMAIL="${EMAIL:-admin@nova.local}"
PWD="${PWD_:-admin1234}"
COOKIES="$(mktemp)"
trap 'rm -f "$COOKIES"' EXIT

PASS=0
FAIL=0
ok()   { echo "OK   $1";       PASS=$((PASS+1)); }
fail() { echo "FAIL $1 — $2";  FAIL=$((FAIL+1)); }

hdr=$(mktemp)
trap 'rm -f "$COOKIES" "$hdr"' EXIT

# 1. POST /api/auth/login → expect 200 + Set-Cookie nova_access_token; HttpOnly; SameSite=Lax
http=$(curl -sS -o /dev/null -w "%{http_code}" -c "$COOKIES" -D "$hdr" \
  -H "Content-Type: application/json" \
  -d "{\"email\":\"$EMAIL\",\"password\":\"$PWD\"}" \
  "$BASE/api/auth/login")
[ "$http" = "200" ] && ok "POST /api/auth/login → 200" || fail "POST /api/auth/login" "got $http"

# 2. Cookie attrs
grep -i "Set-Cookie:.*nova_access_token=" "$hdr" >/dev/null && ok "Set-Cookie nova_access_token present" \
  || fail "Set-Cookie nova_access_token" "header missing"
grep -i "Set-Cookie:.*HttpOnly" "$hdr" >/dev/null && ok "Cookie HttpOnly flag" \
  || fail "HttpOnly flag" "missing"
grep -i "Set-Cookie:.*SameSite=Lax" "$hdr" >/dev/null && ok "Cookie SameSite=Lax" \
  || fail "SameSite=Lax" "missing"

# 3. GET /api/auth/me using cookie jar — should be 200
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES" "$BASE/api/auth/me")
[ "$http" = "200" ] && ok "GET /api/auth/me with cookie → 200" || fail "GET /api/auth/me with cookie" "got $http"

# 4. GET /api/auth/me WITHOUT any auth — should be 401
http=$(curl -sS -o /dev/null -w "%{http_code}" "$BASE/api/auth/me")
[ "$http" = "401" ] && ok "GET /api/auth/me without auth → 401" || fail "GET /api/auth/me without auth" "got $http"

# 5. GET /api/auth/me with stale cookie ?access_token= QUERY — must be 401
#    (this is the dropped path; should NOT auth via query param)
http=$(curl -sS -o /dev/null -w "%{http_code}" "$BASE/api/auth/me?access_token=does-not-matter")
[ "$http" = "401" ] && ok "?access_token= query no longer authenticates → 401" \
  || fail "?access_token= query still works" "got $http"

# 6. GET SSE events endpoint without auth → 401
http=$(curl -sS -o /dev/null -w "%{http_code}" -m 3 \
  "$BASE/api/executions/00000000-0000-0000-0000-000000000000/events")
[ "$http" = "401" ] && ok "SSE without cookie → 401" || fail "SSE without cookie" "got $http"

# 7. GET SSE with cookie — expect 200 (will then 404 the event content for unknown id, but auth passes).
#    Use --max-time so we don't sit forever; with cookie auth should at least get past 401.
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES" -m 3 \
  "$BASE/api/executions/00000000-0000-0000-0000-000000000000/events" || true)
case "$http" in
  200|404) ok "SSE with cookie → $http (auth pass)" ;;
  *)       fail "SSE with cookie auth" "got $http (expected 200/404)" ;;
esac

# 8. Logout clears the cookie
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES" -c "$COOKIES" -X POST "$BASE/api/auth/logout")
[ "$http" = "200" ] && ok "POST /api/auth/logout → 200" || fail "POST /api/auth/logout" "got $http"

# After logout, /api/auth/me with same jar → 401
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES" "$BASE/api/auth/me")
[ "$http" = "401" ] && ok "GET /api/auth/me after logout → 401" || fail "GET /api/auth/me after logout" "got $http"

echo "---"
echo "passed=$PASS failed=$FAIL"
[ "$FAIL" -eq 0 ]
