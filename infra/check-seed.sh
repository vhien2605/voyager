#!/bin/sh
# TC-021: 4 tài khoản mẫu có đúng role ở Keycloak và đúng một hồ sơ trong database.
# Cần: docker compose đang chạy và user-service đã chạy một lần với profile development.
set -u
cd "$(dirname "$0")" || exit 2
set -a
. ./.env
set +a

kc() { docker compose exec -T keycloak /opt/keycloak/bin/kcadm.sh "$@" --config /tmp/kcadm.config; }
sql() { docker compose exec -T postgres-user psql -U voyager -d voyager_user -tAc "$1"; }

kc config credentials --server http://localhost:8180 --realm master \
  --user admin --password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null 2>&1 || {
  echo "Không đăng nhập được Keycloak" >&2
  exit 2
}

failed=0
check() { # email role
  id=$(kc get users -r voyager -q "email=$1" -q exact=true --fields id --format csv --noquotes 2>/dev/null)
  if [ -z "$id" ]; then
    echo "FAIL $1: không có tài khoản"
    failed=1
    return
  fi
  kc get "users/$id/role-mappings/realm" -r voyager --fields name --format csv --noquotes 2>/dev/null |
    grep -qx "$2" || { echo "FAIL $1: thiếu role $2"; failed=1; return; }
  profiles=$(sql "select count(*) from users where user_id = '$id' and email = '$1'")
  [ "$profiles" = 1 ] || { echo "FAIL $1: số hồ sơ = $profiles"; failed=1; return; }
  echo "OK   $1 ($2)"
}

check user@voyager.test USER
check moderator@voyager.test MODERATOR
check admin@voyager.test ADMIN
check superadmin@voyager.test SUPER_ADMIN
exit $failed
