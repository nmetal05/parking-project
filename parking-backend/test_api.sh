#!/bin/bash
BASE="http://localhost:8080/api"

echo "=== 1. Register user ==="
curl -s -X POST "$BASE/auth/register" \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"secret123","name":"Test User"}'

echo -e "\n\n=== 2. Login ==="
RESP=$(curl -s -X POST "$BASE/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"test@example.com","password":"secret123"}')
echo "$RESP"
TOKEN=$(echo "$RESP" | grep -o '"token":"[^"]*"' | cut -d'"' -f4)

echo -e "\n=== 3. List lots ==="
curl -s "$BASE/lots"

echo -e "\n\n=== 4. List spots in lot 1 ==="
curl -s "$BASE/lots/1/spots"

echo -e "\n\n=== 5. Reserve spot 1 ==="
curl -s -X POST "$BASE/spots/reserve" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"spot_id":1}'

echo -e "\n\n=== 6. Check spots (spot 1 should be reserved) ==="
curl -s "$BASE/lots/1/spots"

echo -e "\n\n=== 7. Simulate sensor: car parked (dark) ==="
curl -s -X POST "$BASE/sensors/1/state" \
  -H "Content-Type: application/json" \
  -d '{"light_value": 120}'

echo -e "\n\n=== 8. Check spots (spot 1 should be parked) ==="
curl -s "$BASE/lots/1/spots"

echo -e "\n\n=== 9. Simulate sensor: car left (bright) ==="
curl -s -X POST "$BASE/sensors/1/state" \
  -H "Content-Type: application/json" \
  -d '{"light_value": 950}'

echo -e "\n\n=== 10. Final spot states ==="
curl -s "$BASE/lots/1/spots"

echo -e "\n\n=== 11. My reservations ==="
curl -s "$BASE/reservations" \
  -H "Authorization: Bearer $TOKEN"
echo ""
