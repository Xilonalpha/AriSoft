#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d); trap 'rm -rf "$tmp"' EXIT
cat > "$tmp/curl" <<'MOCK'
#!/usr/bin/env bash
case "$*" in
 *'/models'*) if [[ "$*" == *kilo.ai* ]]; then echo '{"data":[{"id":"test:free"}]}'; else echo '{"data":[{"id":"test","billing_mode":"free"}]}'; fi;;
 *) if [[ "${MOCK_FAIL:-0}" == 1 ]]; then echo '{"choices":[{"message":{"content":""}}]}'; else echo '{"choices":[{"message":{"content":"OK"}}]}'; fi;;
esac
MOCK
chmod +x "$tmp/curl"
PATH="$tmp:$PATH" bash tools/check-free-api.sh
if MOCK_FAIL=1 PATH="$tmp:$PATH" bash tools/check-free-api.sh >/dev/null 2>&1; then echo 'FAIL: accepted empty response'; exit 1; fi
echo 'PASS: rejects empty response (mock test, not live inference)'
