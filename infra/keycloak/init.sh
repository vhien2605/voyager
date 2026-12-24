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

grant_scope() { # <scope> <client>
  local scope client
  scope=$(id_of client-scopes name "$1")
  if [ -z "$scope" ]; then
    "$kc" create client-scopes -r voyager -s "name=$1" -s protocol=openid-connect \
      -s 'attributes."include.in.token.scope"=true'
    scope=$(id_of client-scopes name "$1")
  fi
  client=$(id_of clients clientId "$2")
  "$kc" update "clients/$client/default-client-scopes/$scope" -r voyager
  echo "$2 đã có scope $1"
}

grant_scope profile.ai.read ai-test

# Tạo ở đây, không ở file import, để Keycloak đã có dữ liệu cũng nhận được client này.
if [ -z "$(id_of clients clientId notification-service)" ]; then
  "$kc" create clients -r voyager -s clientId=notification-service -s publicClient=false \
    -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false \
    -s "secret=$KEYCLOAK_NOTIFICATION_CLIENT_SECRET"
fi
grant_scope social.internal.read notification-service
# Keycloak tự gán default-roles-voyager (gồm role USER) cho service account mới, làm token dịch vụ gọi
# được API của thành viên. Gỡ role chưa gán cũng không lỗi, nên chạy lại được.
"$kc" remove-roles -r voyager --uusername service-account-notification-service \
  --rolename default-roles-voyager
echo "notification-service không còn default-roles-voyager"
