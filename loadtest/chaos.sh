#!/usr/bin/env bash
set -euo pipefail

# Chaos check: ingest events, kill the worker mid-flight, bring it back,
# and assert that every accepted event reaches a terminal delivery state.
# Requires the local Compose stack and curl/jq.

BASE_URL="${BASE_URL:-http://localhost:8080}"
COMPOSE="${COMPOSE:-docker compose}"
EVENTS="${EVENTS:-25}"

session="$(curl -fsS -X POST "${BASE_URL}/v1/demo/sessions")"
api_key="$(printf '%s' "$session" | jq -r '.apiKey')"

echo "Sending ${EVENTS} events"
for i in $(seq 1 "$EVENTS"); do
  curl -fsS -X POST "${BASE_URL}/v1/events" \
    -H "Content-Type: application/json" \
    -H "X-Api-Key: ${api_key}" \
    -H "Idempotency-Key: chaos-${i}-$(date +%s%N)" \
    -d '{"type":"invoice.paid","payload":{"n":'"$i"'}}' >/dev/null
done

echo "Killing worker while deliveries are in flight"
$COMPOSE kill worker

sleep 3
echo "Restarting worker"
$COMPOSE start worker

deadline=$((SECONDS + 90))
while (( SECONDS < deadline )); do
  body="$(curl -fsS "${BASE_URL}/v1/deliveries?limit=100" -H "X-Api-Key: ${api_key}")"
  pending="$(printf '%s' "$body" | jq '[.[] | select(.status != "SUCCEEDED" and .status != "DLQ")] | length')"
  total="$(printf '%s' "$body" | jq 'length')"
  echo "deliveries=${total} unfinished=${pending}"
  if [[ "$total" -ge "$EVENTS" && "$pending" -eq 0 ]]; then
    echo "Chaos check passed: 0 events lost"
    exit 0
  fi
  sleep 2
done

echo "Chaos check failed: some deliveries never reached a terminal state" >&2
exit 1
