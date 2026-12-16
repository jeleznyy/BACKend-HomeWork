#!/usr/bin/env bash
set -euo pipefail

base_url=${BASE_URL:-http://localhost:8080}
admin="admin:${APP_ADMIN_PASSWORD:?Укажите APP_ADMIN_PASSWORD, который передали приложению}"
run="$(date +%s)-$RANDOM-$RANDOM"
alice="alice-$run"
bob="bob-$run"
password="RentalDemo-$run"
alice_login="$alice:$password"
bob_login="$bob:$password"
anonymous=""

temp="$(mktemp -d)"
trap 'rm -f -- "$temp/body" "$temp/headers"; rmdir -- "$temp"' EXIT

fail() {
    printf 'Ошибка: %s\n' "$*" >&2
    exit 1
}

expect() {
    local expected="$1" credentials="$2" method="$3" route="$4" status
    shift 4
    local -a auth=()
    if [[ -n "$credentials" ]]; then
        auth=(--user "$credentials")
    fi

    status="$(curl --silent --show-error --max-time 15 \
        "${auth[@]}" --request "$method" "$base_url$route" "$@" \
        --output "$temp/body" --dump-header "$temp/headers" --write-out '%{http_code}')"
    body="$(<"$temp/body")"
    printf '%s %s → %s\n' "$method" "$route" "$status"
    [[ "$status" == "$expected" ]] || fail "ожидали $expected, получили $status. $body"
}

json() {
    local expected="$1" credentials="$2" method="$3" route="$4" payload="$5"
    expect "$expected" "$credentials" "$method" "$route" \
        --header 'Content-Type: application/json' --data "$payload"
}

created_id() {
    local line
    while IFS= read -r line; do
        if [[ "$line" =~ ^[Ll]ocation:[[:blank:]]*/[^/]+/([0-9]+) ]]; then
            printf '%s\n' "${BASH_REMATCH[1]}"
            return
        fi
    done < "$temp/headers"
    fail 'в ответе 201 нет Location с ID'
}

contains() {
    [[ "$body" =~ $1 ]] || fail "ответ не содержит $1. $body"
}

# Регистрация и вход
expect 200 "$anonymous" GET /ping
expect 401 "$anonymous" GET /bikes
expect 401 "$anonymous" GET /accounts/me
json 201 "$anonymous" POST /accounts "{\"username\":\"$alice\",\"password\":\"$password\"}"
json 409 "$anonymous" POST /accounts "{\"username\":\"${alice^^}\",\"password\":\"$password\"}"
json 409 "$anonymous" POST /accounts "{\"username\":\"admin\",\"password\":\"$password\"}"
json 201 "$anonymous" POST /accounts "{\"username\":\"$bob\",\"password\":\"$password\"}"
json 400 "$anonymous" POST /accounts "{\"username\":\"role-$run\",\"password\":\"$password\",\"role\":\"ADMIN\"}"
expect 401 "$alice:wrong-password" GET /accounts/me
expect 200 "$alice_login" GET /accounts/me
contains "\"username\"[[:space:]]*:[[:space:]]*\"$alice\""
contains '"role"[[:space:]]*:[[:space:]]*"USER"'
expect 200 "$admin" GET /accounts/me
contains '"role"[[:space:]]*:[[:space:]]*"ADMIN"'

# Только администратор управляет парком
model="Demo-$run"
json 403 "$alice_login" POST /bikes "{\"model\":\"$model\"}"
expect 200 "$admin" GET "/bikes?model=$model"
[[ "$body" == '[]' ]] || fail 'запрещённое создание изменило парк'

bikes=()
for label in A B C D E; do
    json 201 "$admin" POST /bikes "{\"model\":\"$model-$label\"}"
    bikes+=("$(created_id)")
done
bike="${bikes[0]}"
spare="${bikes[4]}"

expect 200 "$admin" GET "/bikes/$bike"
bike_before="$body"
json 403 "$alice_login" PUT "/bikes/$bike" '{"model":"Forbidden change"}'
expect 403 "$bob_login" DELETE "/bikes/$bike"
expect 200 "$admin" GET "/bikes/$bike"
[[ "$body" == "$bike_before" ]] || fail 'после отказа изменился велосипед'
json 200 "$admin" PUT "/bikes/$bike" "{\"model\":\"$model-Renamed\"}"

# Свои клиенты и проверка прав на операции с чужим клиентом
alice_name="Alice-$run"
bob_name="Bob-$run"
json 201 "$alice_login" POST /customers "{\"name\":\"$alice_name\",\"type\":\"regular\"}"
alice_customer="$(created_id)"
json 201 "$bob_login" POST /customers "{\"name\":\"$bob_name\",\"type\":\"premium\"}"
bob_customer="$(created_id)"
json 200 "$alice_login" PUT "/customers/$alice_customer" "{\"name\":\"$alice_name\",\"type\":\"regular\"}"

expect 200 "$alice_login" GET "/customers?type=regular&name=$alice_name"
contains "$alice_name"
expect 200 "$bob_login" GET "/customers?name=$alice_name"
[[ "$body" == '[]' ]] || fail 'список выдал чужого клиента'
expect 200 "$admin" GET "/customers/$alice_customer"
customer_before="$body"

expect 404 "$bob_login" GET "/customers/$alice_customer"
json 404 "$bob_login" PUT "/customers/$alice_customer" '{"name":"Forbidden change","type":"premium"}'
expect 404 "$bob_login" DELETE "/customers/$alice_customer"
json 404 "$bob_login" POST "/customers/$alice_customer/rentals" "{\"bikeId\":$bike}"
json 404 "$bob_login" POST "/customers/$alice_customer/returns" "{\"bikeId\":$bike}"

expect 200 "$admin" GET "/customers/$alice_customer"
[[ "$body" == "$customer_before" ]] || fail 'после отказа изменился клиент'
expect 200 "$alice_login" GET "/bikes/$bike"
contains '"available"[[:space:]]*:[[:space:]]*true'

# Свой прокат, общая доступность и скрытые данные чужой выдачи
json 200 "$alice_login" POST "/customers/$alice_customer/rentals" "{\"bikeId\":$bike}"
json 409 "$alice_login" POST "/customers/$alice_customer/rentals" "{\"bikeId\":$spare}"
expect 409 "$admin" DELETE "/bikes/$bike"
expect 409 "$alice_login" DELETE "/customers/$alice_customer"

expect 200 "$alice_login" GET "/bikes/$bike"
rental_before="$body"
contains "\"customerId\"[[:space:]]*:[[:space:]]*$alice_customer[,}]"
expect 200 "$bob_login" GET "/bikes/$bike"
contains '"available"[[:space:]]*:[[:space:]]*false'
contains '"customerId"[[:space:]]*:[[:space:]]*null'
expect 200 "$bob_login" GET "/bikes?model=$model-Renamed&available=false"
contains "$model-Renamed"
contains '"customerId"[[:space:]]*:[[:space:]]*null'
expect 200 "$bob_login" GET "/bikes/with-customers?model=$model-Renamed&available=false"
contains '"available"[[:space:]]*:[[:space:]]*false'
contains '"customer"[[:space:]]*:[[:space:]]*null'
contains '"rentedAt"[[:space:]]*:[[:space:]]*null'
expect 200 "$admin" GET "/bikes/with-customers?model=$model-Renamed&available=false"
contains "$alice_name"
contains '"rentedAt"[[:space:]]*:[[:space:]]*"[^"]+"'

json 409 "$bob_login" POST "/customers/$bob_customer/returns" "{\"bikeId\":$bike}"
expect 200 "$alice_login" GET "/bikes/$bike"
[[ "$body" == "$rental_before" ]] || fail 'после отказа изменилась аренда'

# Лимиты тарифов, возврат и откат создания клиента при занятом велосипеде
for id in "${bikes[@]:1:3}"; do
    json 200 "$bob_login" POST "/customers/$bob_customer/rentals" "{\"bikeId\":$id}"
done
json 409 "$bob_login" POST "/customers/$bob_customer/rentals" "{\"bikeId\":$spare}"
json 409 "$bob_login" PUT "/customers/$bob_customer" "{\"name\":\"$bob_name\",\"type\":\"regular\"}"
for id in "${bikes[@]:1:3}"; do
    json 200 "$bob_login" POST "/customers/$bob_customer/returns" "{\"bikeId\":$id}"
done

rejected="Rejected-$run"
json 409 "$bob_login" POST /customers/with-rental "{\"name\":\"$rejected\",\"type\":\"regular\",\"bikeId\":$bike}"
expect 200 "$admin" GET "/customers?name=$rejected"
[[ "$body" == '[]' ]] || fail 'клиент остался после неудачной выдачи'

json 200 "$alice_login" POST "/customers/$alice_customer/returns" "{\"bikeId\":$bike}"
json 409 "$alice_login" POST "/customers/$alice_customer/returns" "{\"bikeId\":$bike}"
json 201 "$bob_login" POST /customers/with-rental "{\"name\":\"New-$run\",\"type\":\"regular\",\"bikeId\":$bike}"
new_customer="$(created_id)"
contains "\"customerId\"[[:space:]]*:[[:space:]]*$new_customer[,}]"
json 200 "$bob_login" POST "/customers/$new_customer/returns" "{\"bikeId\":$bike}"

# Некорректные запросы
json 400 "$admin" POST /bikes '{"model":" "}'
json 400 "$admin" POST /bikes '{"model":123}'
json 400 "$admin" POST /bikes '{"model":"A","model":"B"}'
expect 415 "$admin" POST /bikes --header 'Content-Type: text/plain' --data '{"model":"Wrong type"}'
expect 400 "$alice_login" GET '/bikes?available=yes'
expect 400 "$alice_login" GET '/bikes?model=A&model=B'
expect 400 "$alice_login" GET /bikes/0
expect 400 "$alice_login" GET '/customers?type=vip'
json 400 "$alice_login" POST "/customers/$alice_customer/rentals" "{\"bikeId\":\"$bike\"}"

# Удаляем созданные в сценарии карточки и велосипеды
expect 204 "$alice_login" DELETE "/customers/$alice_customer"
expect 204 "$admin" DELETE "/customers/$bob_customer"
expect 204 "$bob_login" DELETE "/customers/$new_customer"
for id in "${bikes[@]}"; do
    expect 204 "$admin" DELETE "/bikes/$id"
done
printf 'Все проверки прошли.\n'
