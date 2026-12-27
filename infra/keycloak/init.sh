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

# Client của service gọi API nội bộ. Tạo ở đây, không ở file import, để Keycloak đã có dữ liệu cũng nhận được.
service_client() { # <client> <secret> <scope>...
  local client_id
  client_id="$(id_of clients clientId "$1")"
  if [ -z "$client_id" ]; then
    "$kc" create clients -r voyager -s "clientId=$1" -s publicClient=false \
      -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false \
      -s "secret=$2"
  else
    # Client đã có (Keycloak giữ dữ liệu cũ): đặt lại secret theo infra/.env để service xin được token.
    "$kc" update "clients/$client_id" -r voyager -s "secret=$2"
    echo "$1 đã cập nhật secret"
  fi
  local scope_name
  for scope_name in "${@:3}"; do
    grant_scope "$scope_name" "$1"
  done
  # Keycloak tự gán default-roles-voyager (gồm role USER) cho service account mới, làm token dịch vụ gọi
  # được API của thành viên. Gỡ role chưa gán cũng không lỗi, nên chạy lại được.
  "$kc" remove-roles -r voyager --uusername "service-account-$1" --rolename default-roles-voyager
  echo "$1 không còn default-roles-voyager"
}

service_client notification-service "$KEYCLOAK_NOTIFICATION_CLIENT_SECRET" social.internal.read
service_client community-service "$KEYCLOAK_COMMUNITY_CLIENT_SECRET" \
  social.internal.read search.internal.read profile.internal.read
service_client messaging-service "$KEYCLOAK_MESSAGING_CLIENT_SECRET" \
  social.internal.read posts.internal.read search.internal.read
service_client recommend-service "$KEYCLOAK_RECOMMEND_CLIENT_SECRET" messages.internal.read posts.index.read
# trip-service: bạn bè và tên thành viên (trip-core ADR-034).
service_client trip-service "$KEYCLOAK_TRIP_CLIENT_SECRET" social.internal.read
