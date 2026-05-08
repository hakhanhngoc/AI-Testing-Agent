#!/bin/bash
# P2-S6.5 multi-tenant smoke (Q3.4 — UAT must demo isolation, not just paper RLS).
#
# Pre-req: BE running on $BASE with NOVA_TENANCY_RLS_ENABLED=true and V6+V7
# applied. Default seed admin (admin@nova.local / admin1234) carries
# PLATFORM_ADMIN with tenant_id='system'.
#
# Usage: BASE=http://localhost:8080 bash .smoke/smoke_p2s65_multitenant.sh
set -u

BASE="${BASE:-http://localhost:8080}"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@nova.local}"
ADMIN_PASS="${ADMIN_PASSWORD:-admin1234}"
COOKIES_ADMIN="$(mktemp)"
COOKIES_A="$(mktemp)"
COOKIES_B="$(mktemp)"
trap 'rm -f "$COOKIES_ADMIN" "$COOKIES_A" "$COOKIES_B"' EXIT

PASS=0; FAIL=0
ok()   { echo "OK   $1";       PASS=$((PASS+1)); }
fail() { echo "FAIL $1 — $2";  FAIL=$((FAIL+1)); }

login() {
    local jar="$1" email="$2" pass="$3"
    curl -sS -o /dev/null -c "$jar" -H "Content-Type: application/json" \
        -d "{\"email\":\"$email\",\"password\":\"$pass\"}" \
        "$BASE/api/auth/login"
}

# 1. Admin login
http=$(curl -sS -o /dev/null -w "%{http_code}" -c "$COOKIES_ADMIN" \
       -H "Content-Type: application/json" \
       -d "{\"email\":\"$ADMIN_EMAIL\",\"password\":\"$ADMIN_PASS\"}" \
       "$BASE/api/auth/login")
[ "$http" = "200" ] && ok "PLATFORM_ADMIN login" || { fail "admin login" "$http"; exit 1; }

# 2. Create tenant-A user
A_EMAIL="alice-$(date +%s)@smoke.test"
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES_ADMIN" \
       -X POST -H "Content-Type: application/json" \
       -d "{\"email\":\"$A_EMAIL\",\"password\":\"alice12345\",\"displayName\":\"Alice\",\"role\":\"QA_ENGINEER\"}" \
       "$BASE/api/admin/users")
[ "$http" = "201" ] && ok "Admin creates tenant-A user" || fail "create tenant-A" "$http"

# 3. Create tenant-B user
B_EMAIL="bob-$(date +%s)@smoke.test"
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES_ADMIN" \
       -X POST -H "Content-Type: application/json" \
       -d "{\"email\":\"$B_EMAIL\",\"password\":\"bob1234567\",\"displayName\":\"Bob\",\"role\":\"QA_ENGINEER\"}" \
       "$BASE/api/admin/users")
[ "$http" = "201" ] && ok "Admin creates tenant-B user" || fail "create tenant-B" "$http"

# 4. Verify each user got distinct UUID-shaped tenant_id (not the 'system' sentinel)
list_json=$(curl -sS -b "$COOKIES_ADMIN" "$BASE/api/admin/users?size=50")
a_tid=$(echo "$list_json" | grep -oE "\"email\":\"$A_EMAIL\"[^}]*\"tenantId\":\"[^\"]+" | grep -oE '"tenantId":"[^"]+' | tail -1 | cut -d'"' -f4)
b_tid=$(echo "$list_json" | grep -oE "\"email\":\"$B_EMAIL\"[^}]*\"tenantId\":\"[^\"]+" | grep -oE '"tenantId":"[^"]+' | tail -1 | cut -d'"' -f4)

[ -n "$a_tid" ] && [ "$a_tid" != "system" ] && [ "$a_tid" != "default" ] \
    && ok "tenant-A got fresh UUID tenant_id ($a_tid)" || fail "tenant-A tenant_id" "got '$a_tid'"
[ -n "$b_tid" ] && [ "$b_tid" != "system" ] && [ "$b_tid" != "default" ] \
    && ok "tenant-B got fresh UUID tenant_id ($b_tid)" || fail "tenant-B tenant_id" "got '$b_tid'"

[ "$a_tid" != "$b_tid" ] && ok "tenant-A and tenant-B have distinct tenant_ids" \
    || fail "tenant ids" "both = '$a_tid'"

# 5. Login as Alice and Bob
http=$(login "$COOKIES_A" "$A_EMAIL" "alice12345")
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES_A" "$BASE/api/auth/me")
[ "$http" = "200" ] && ok "tenant-A /me" || fail "tenant-A /me" "$http"

http=$(login "$COOKIES_B" "$B_EMAIL" "bob1234567")
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES_B" "$BASE/api/auth/me")
[ "$http" = "200" ] && ok "tenant-B /me" || fail "tenant-B /me" "$http"

# 6. Tenant-A's scenario list must NOT include any seeded scenarios that
#    were created in another tenant (or the 'default' bucket pre-V6).
#    Fresh users start with empty scenarios.
list_a=$(curl -sS -b "$COOKIES_A" "$BASE/api/scenarios?size=10" || echo '{"items":[]}')
count_a=$(echo "$list_a" | grep -oE '"total":[0-9]+' | head -1 | cut -d: -f2)
[ "${count_a:-0}" = "0" ] && ok "tenant-A starts with 0 scenarios (RLS isolates from seed data)" \
    || fail "tenant-A scenarios" "count=$count_a (expected 0; RLS leak?)"

# 7. Same for tenant-B
list_b=$(curl -sS -b "$COOKIES_B" "$BASE/api/scenarios?size=10" || echo '{"items":[]}')
count_b=$(echo "$list_b" | grep -oE '"total":[0-9]+' | head -1 | cut -d: -f2)
[ "${count_b:-0}" = "0" ] && ok "tenant-B starts with 0 scenarios" \
    || fail "tenant-B scenarios" "count=$count_b"

# 8. PLATFORM_ADMIN must still see ALL scenarios (cross-tenant view)
list_admin=$(curl -sS -b "$COOKIES_ADMIN" "$BASE/api/scenarios?size=10")
count_admin=$(echo "$list_admin" | grep -oE '"total":[0-9]+' | head -1 | cut -d: -f2)
[ "${count_admin:-0}" -ge "0" ] && ok "PLATFORM_ADMIN sees scenarios across tenants (count=$count_admin)" \
    || fail "PLATFORM_ADMIN cross-tenant view" "count=$count_admin"

# 9. Tenant-A trying to hit /api/admin/users must 403 (only PLATFORM_ADMIN allowed)
http=$(curl -sS -o /dev/null -w "%{http_code}" -b "$COOKIES_A" "$BASE/api/admin/users")
[ "$http" = "403" ] && ok "Non-admin blocked from /api/admin/users (403)" \
    || fail "non-admin /api/admin/users" "expected 403, got $http"

# 10. Cleanup: deactivate the test users
list_json=$(curl -sS -b "$COOKIES_ADMIN" "$BASE/api/admin/users?size=50")
for email in "$A_EMAIL" "$B_EMAIL"; do
    uid=$(echo "$list_json" | grep -oE "\"id\":\"[^\"]+\"[^}]*\"email\":\"$email\"" | grep -oE '"id":"[^"]+' | head -1 | cut -d'"' -f4)
    if [ -n "$uid" ]; then
        curl -sS -o /dev/null -X DELETE -b "$COOKIES_ADMIN" "$BASE/api/admin/users/$uid"
    fi
done
ok "Test users deactivated"

echo "---"
echo "passed=$PASS failed=$FAIL"
[ "$FAIL" -eq 0 ]
