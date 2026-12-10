#!/usr/bin/env bash
# End-to-end smoke test against a running BookKaro (docker compose up).
# Needs: curl, python3.   Usage: scripts/smoke-test.sh [base-url]
set -euo pipefail
B="${1:-http://localhost:3000}/api/v1"   # through the API gateway
json() { python3 -c "import json,sys; d=json.load(sys.stdin); print($1)"; }
uuid() { python3 -c 'import uuid; print(uuid.uuid4())'; }
step() { printf '\n\033[1;35m== %s\033[0m\n' "$*"; }

# The services answer before their demo data is ready: catalog seeds the shows, then booking builds each seat map
# from the ShowScheduled events (Kafka). Wait for that data instead of failing on the first empty answer.
# until_ok <seconds> <command...>: run the command every 2 s until it succeeds (prints its output) or time runs out.
until_ok() {
  local deadline=$((SECONDS + $1)); shift
  until "$@" 2>/dev/null; do
    [ "$SECONDS" -lt "$deadline" ] || { echo "timed out waiting for: $*" >&2; return 1; }
    sleep 2
  done
}
first_movie() { curl -sf "$B/movies?city=Mumbai&size=1" | json "d['content'][0]['id']"; }
last_show()   { curl -sf "$B/movies/$1/showtimes?city=Mumbai" | json "[s['showId'] for v in d['venues'] for s in v['shows']][-1]"; }
free_seats()  { curl -sf "$B/seat-maps/$1" | json "[s['id'] for r in d['rows'] for s in r['seats'] if s['status']=='AVAILABLE'][:2]" | tr -d ' ' | grep -v '^\[\]$'; }

step "Catalog (waits up to 3 min for the demo data)"
curl -sf "$B/cities" | json "', '.join(c['name'] for c in d)"
MOVIE=$(until_ok 180 first_movie)
SHOW=$(until_ok 60 last_show "$MOVIE")
echo "movie=$MOVIE show=$SHOW"
SEATS=$(until_ok 120 free_seats "$SHOW")
echo "seats=$SEATS"

step "Login"
TOKEN=$(curl -sf -X POST "$B/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"demo@bookkaro.dev","password":"Demo@1234"}' | json "d['token']")
AUTH="Authorization: Bearer $TOKEN"

step "Hold seats with an Idempotency-Key (twice -> same booking)"
KEY=$(uuid)
BODY="{\"showId\":$SHOW,\"seatIds\":$SEATS,\"couponCode\":\"FIRST50\"}"
BID=$(curl -sf -X POST "$B/bookings" -H "$AUTH" -H "Idempotency-Key: $KEY" -H 'Content-Type: application/json' -d "$BODY" | json "d['id']")
BID2=$(curl -sf -X POST "$B/bookings" -H "$AUTH" -H "Idempotency-Key: $KEY" -H 'Content-Type: application/json' -d "$BODY" | json "d['id']")
echo "booking=$BID retry=$BID2"; [ "$BID" = "$BID2" ]

step "Declined card, then UPI"
curl -sf -X POST "$B/payments" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"bookingId\":$BID,\"method\":\"CARD\",\"cardNumber\":\"4000000000000002\"}" | json "d['status'], d['failureReason']"
curl -sf -X POST "$B/payments" -H "$AUTH" -H "Idempotency-Key: $(uuid)" -H 'Content-Type: application/json' \
  -d "{\"bookingId\":$BID,\"method\":\"UPI\",\"upiId\":\"success@bookkaro\"}" | json "d['status']"
for _ in $(seq 1 20); do
  STATUS=$(curl -sf "$B/bookings/$BID" -H "$AUTH" | json "d['status']")
  [ "$STATUS" = "CONFIRMED" ] && break; sleep 0.5
done
echo "booking status: $STATUS"; [ "$STATUS" = "CONFIRMED" ]

step "Race: 20 parallel holds for ONE seat (expect exactly one 201)"
SEAT=$(curl -sf "$B/seat-maps/$SHOW" | json "[s['id'] for r in d['rows'] for s in r['seats'] if s['status']=='AVAILABLE'][0]")
for _ in $(seq 1 20); do
  curl -s -o /dev/null -w '%{http_code}\n' -X POST "$B/bookings" -H "$AUTH" -H 'Content-Type: application/json' \
    -d "{\"showId\":$SHOW,\"seatIds\":[$SEAT]}" &
done | sort | uniq -c
wait

step "Cancel -> refund -> notifications"
curl -sf "$B/bookings/$BID/refund-quote" -H "$AUTH" | json "d['message']"
curl -sf -X POST "$B/bookings/$BID/cancel" -H "$AUTH" | json "d['status'], d['refundAmount']" || echo "(cancellation not allowed this close to the show)"
sleep 2
curl -sf "$B/notifications" -H "$AUTH" | json "'\n'.join(n['title'] for n in d['items'][:6])"

step "Gen AI"
curl -sf "$B/assistant/status"; echo
curl -sf -X POST "$B/assistant/smart-search" -H 'Content-Type: application/json' -d '{"query":"funny hindi movie in pune"}' \
  | json "d['understood'], [m['title'] for m in d['movies']]"

printf '\n\033[1;32mAll good!\033[0m\n'
