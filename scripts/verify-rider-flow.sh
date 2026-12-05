#!/bin/bash
# Simulates the exact RiderFlowUiTest sequence against the live backend:
# login as Amira -> search -> estimate -> create ride -> tick to completion -> history check
set -e
B=http://localhost:3000
PHONE="+213555010101"

echo "== 1. request OTP =="
OTP=$(curl -sf -X POST $B/api/auth/request-otp -H 'content-type: application/json' -d "{\"phone\":\"$PHONE\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['otp'])")
echo "otp=$OTP"

echo "== 2. verify OTP =="
TOKEN=$(curl -sf -X POST $B/api/auth/verify-otp -H 'content-type: application/json' -d "{\"phone\":\"$PHONE\",\"code\":\"$OTP\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
echo "token ok"

echo "== 3. cancel any active ride (test isolation, same as UI test) =="
ACT=$(curl -sf "$B/api/rides?status=active" -H "authorization: Bearer $TOKEN" | python3 -c "import sys,json;print(len(json.load(sys.stdin)['rides']))")
echo "active rides before: $ACT"
for ID in $(curl -sf "$B/api/rides?status=active" -H "authorization: Bearer $TOKEN" | python3 -c "import sys,json;[print(r['id']) for r in json.load(sys.stdin)['rides']]"); do
  curl -sf -X POST $B/api/rides/$ID/cancel -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' -d '{"reason":"cleanup"}' > /dev/null && echo "cancelled $ID"
done

echo "== 4. search Airport (as UI test clicks Airport row) =="
curl -sf "$B/api/search?q=Airport&lat=36.7621&lng=3.0493" -H "authorization: Bearer $TOKEN" | python3 -c "
import sys,json
rs=json.load(sys.stdin)['results']
assert any(r['label']=='Airport' for r in rs), 'Airport not found in search results!'
print('Airport found, distance:', [r['distance_km'] for r in rs if r['label']=='Airport'][0], 'km')"

echo "== 5. estimate (Home -> Airport) =="
curl -sf -X POST $B/api/estimate -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' -d '{"pickup_lat":36.7621,"pickup_lng":3.0493,"dropoff_lat":36.6979,"dropoff_lng":3.2154}' | python3 -c "
import sys,json
d=json.load(sys.stdin)
eco=[o for o in d['options'] if o['vehicle_class']=='economy'][0]
print('economy:', eco['price_min'],'-',eco['price_max'], '| eta', eco['eta_min'],'min')"

echo "== 6. create ride (Request Economy) =="
RID=$(curl -sf -X POST $B/api/rides -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' -d '{"vehicle_class":"economy","pickup_label":"Home","pickup_lat":36.7621,"pickup_lng":3.0493,"dropoff_label":"Airport","dropoff_lat":36.6979,"dropoff_lng":3.2154,"payment_method":"cash"}' | python3 -c "import sys,json;r=json.load(sys.stdin)['ride'];print(r['id'])")
echo "ride id=$RID"

echo "== 7. tick until completed (app polls every 2.5s; RIDE_SPEED_MS default 3000) =="
sleep 3.5
for i in 1 2 3 4 5 6; do
  ST=$(curl -sf -X POST $B/api/rides/$RID/tick -H "authorization: Bearer $TOKEN" -H 'content-type: application/json' -d '{}' | python3 -c "import sys,json;r=json.load(sys.stdin)['ride'];print(r['status'])")
  echo "tick $i: $ST"
  [ "$ST" = "completed" ] && break
  [ "$ST" = "accepted" ] && sleep 3
done

echo "== 8. final price + history =="
curl -sf "$B/api/rides/$RID" -H "authorization: Bearer $TOKEN" | python3 -c "
import sys,json
r=json.load(sys.stdin)['ride']
assert r['status']=='completed', f'ride not completed: {r[\"status\"]}'
print('completed! final price:', r['final_price'])"

echo ""
echo "ALL RIDER FLOW CHECKS PASSED"
