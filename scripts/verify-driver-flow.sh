#!/bin/bash
# Simulates the exact DriverFlowUiTest sequence against the live backend:
# fresh driver signup -> online -> rider creates ride -> dev reassign -> accept -> status steps -> completed
set -e
B=http://localhost:3000
TS=$(date +%s)
DRIVER_PHONE="+21355588${TS: -6}"
RIDER_PHONE="+213555777501"
PLATE="777 ${TS: -3} 16"

echo "== 1. driver login (fresh user) =="
OTP=$(curl -sf -X POST $B/api/auth/request-otp -H 'content-type: application/json' -d "{\"phone\":\"$DRIVER_PHONE\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['otp'])")
DTOK=$(curl -sf -X POST $B/api/auth/verify-otp -H 'content-type: application/json' -d "{\"phone\":\"$DRIVER_PHONE\",\"code\":\"$OTP\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
echo "driver token ok ($DRIVER_PHONE)"

echo "== 2. driver signup with unique plate =="
curl -sf -X POST $B/api/driver/signup -H "authorization: Bearer $DTOK" -H 'content-type: application/json' -d "{\"car_model\":\"Kia Picanto\",\"car_color\":\"Red\",\"plate\":\"$PLATE\",\"vehicle_class\":\"economy\"}" | python3 -c "import sys,json;print('driver id:', json.load(sys.stdin)['driver']['id'])"

echo "== 3. driver online =="
curl -sf -X POST $B/api/driver/online -H "authorization: Bearer $DTOK" -H 'content-type: application/json' -d '{"online":true,"lat":36.7538,"lng":3.0588}' | python3 -c "import sys,json;print('online:', json.load(sys.stdin)['driver']['online'])"

echo "== 4. rider creates ride =="
ROTP=$(curl -sf -X POST $B/api/auth/request-otp -H 'content-type: application/json' -d "{\"phone\":\"$RIDER_PHONE\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['otp'])")
RTOK=$(curl -sf -X POST $B/api/auth/verify-otp -H 'content-type: application/json' -d "{\"phone\":\"$RIDER_PHONE\",\"code\":\"$ROTP\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
curl -sf -X POST $B/api/rides -H "authorization: Bearer $RTOK" -H 'content-type: application/json' -d '{"vehicle_class":"economy","pickup_label":"Rue Didouche Mourad","pickup_lat":36.7621,"pickup_lng":3.0493,"dropoff_label":"Grande Poste","dropoff_lat":36.7719,"dropoff_lng":3.0589}' | python3 -c "import sys,json;print('ride id:', json.load(sys.stdin)['ride']['id'])"

echo "== 5. find driver by plate (admin) + dev reassign =="
ATOK=$(curl -sf -X POST $B/api/admin/login -H 'content-type: application/json' -d '{"username":"admin","password":"openride"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['token'])")
DUP=$(curl -sf "$B/api/admin/drivers" -H "authorization: Bearer $ATOK" | python3 -c "
import sys,json
ds=json.load(sys.stdin)['drivers']
m=[d['phone'] for d in ds if d['plate']=='$PLATE']
assert m, 'plate not found'
print(m[0])")
echo "driver user phone: $DUP"
RIDE_ID=$(curl -sf -X POST $B/api/dev/assign-ride -H 'content-type: application/json' -d "{\"driver_user_phone\":\"$DUP\",\"rider_phone\":\"$RIDER_PHONE\"}" | python3 -c "import sys,json;print(json.load(sys.stdin)['ride']['id'])")
echo "reassigned ride: $RIDE_ID"

echo "== 6. driver sees request =="
curl -sf "$B/api/driver/requests" -H "authorization: Bearer $DTOK" | python3 -c "
import sys,json
rs=json.load(sys.stdin)['requests']
assert any(r['id']==$RIDE_ID for r in rs), 'request not visible to driver'
print('NEW REQUEST visible, rider:', rs[0]['rider_name'])"

echo "== 7. accept =="
curl -sf -X POST $B/api/driver/rides/$RIDE_ID/accept -H "authorization: Bearer $DTOK" -H 'content-type: application/json' -d '{}' | python3 -c "import sys,json;print('status:', json.load(sys.stdin)['ride']['status'])"

echo "== 8. status steps (retry while accepted, like UI test) =="
DEADLINE=$((SECONDS+120))
declare -a STEPS=("arriving" "arrived" "in_progress" "completed")
IDX=0
while [ $SECONDS -lt $DEADLINE ] && [ $IDX -lt 4 ]; do
  ST=$(curl -sf -X POST $B/api/driver/status -H "authorization: Bearer $DTOK" -H 'content-type: application/json' -d "{\"ride_id\":$RIDE_ID}" | python3 -c "import sys,json;print(json.load(sys.stdin)['ride']['status'])")
  echo "step -> $ST"
  if [ "$ST" = "${STEPS[$IDX]}" ]; then IDX=$((IDX+1)); fi
  [ "$ST" = "accepted" ] && sleep 3
done

echo "== 9. earnings reflect the trip =="
curl -sf "$B/api/driver/earnings" -H "authorization: Bearer $DTOK" | python3 -c "
import sys,json
d=json.load(sys.stdin)
print('today trips:', d['today']['trips'], '| total: $', d['today']['total'])"

[ "$ST" = "completed" ] && echo "" && echo "ALL DRIVER FLOW CHECKS PASSED" || (echo "FAILED: ended at $ST" && exit 1)
