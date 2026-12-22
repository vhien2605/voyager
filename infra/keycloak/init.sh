#!/bin/bash
# Chạy được nhiều lần: chỉ thêm những gì còn thiếu.
set -euo pipefail
kc=/opt/keycloak/bin/kcadm.sh

for _ in $(seq 90); do
  "$kc" config credentials --server http://keycloak:8180 --realm master \
    --user admin --password "$KEYCLOAK_ADMIN_PASSWORD" >/dev/null 2>&1 &&
    "$kc" get realms/voyager >/dev/null 2>&1 && break
  sleep 2
done

id_of() { # <đường dẫn> <trường tên> <tên>; image không có awk
  "$kc" get "$1" -r voyager --fields "id,$2" --format csv --noquotes |
    while IFS=, read -r id name; do
      if [ "$name" = "$3" ]; then echo "$id"; fi
    done
}

scope=$(id_of client-scopes name profile.ai.read)
if [ -z "$scope" ]; then
  "$kc" create client-scopes -r voyager -s name=profile.ai.read -s protocol=openid-connect \
    -s 'attributes."include.in.token.scope"=true'
  scope=$(id_of client-scopes name profile.ai.read)
fi
client=$(id_of clients clientId ai-test)
"$kc" update "clients/$client/default-client-scopes/$scope" -r voyager
echo "ai-test đã có scope profile.ai.read"
