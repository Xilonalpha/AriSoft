#!/usr/bin/env bash
set -euo pipefail
passed=0
for base in https://ai-gateway.kilo.ai/api/v1 https://blockrun.ai/api/v1; do
  echo "=== $base ==="
  if ! model=$(curl -fsS --max-time 20 "$base/models" | python3 -c 'import json,sys; d=json.load(sys.stdin)["data"]; print(next((x["id"] for x in d if (x["id"].endswith(":free") if "kilo.ai" in sys.argv[1] else x.get("billing_mode")=="free")),""))' "$base"); then echo 'FAIL catalog'; continue; fi
  if [[ -z "$model" ]]; then echo 'FAIL no free model'; continue; fi
  payload=$(python3 -c 'import json,sys; print(json.dumps(dict(model=sys.argv[1],messages=[dict(role="user",content="Reply with OK")],max_tokens=32)))' "$model")
  if curl -fsS --max-time 40 -H 'Content-Type: application/json' -d "$payload" "$base/chat/completions" | python3 -c 'import json,sys; d=json.load(sys.stdin); t=d["choices"][0]["message"]["content"]; assert isinstance(t,str) and t.strip(); print("PASS nonempty completion:",t[:100])'; then passed=$((passed+1)); else echo 'FAIL completion'; fi
done
echo "Providers passed: $passed/2"
[[ "$passed" -eq 2 ]]
