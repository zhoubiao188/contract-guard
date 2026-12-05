#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

AGENT_JAR="$ROOT/agent-service/target/agent-service-1.0.0.jar"
GATEWAY_JAR="$ROOT/gateway/target/gateway-1.0.0.jar"

if [[ ! -f "$AGENT_JAR" || ! -f "$GATEWAY_JAR" ]]; then
  echo "Building backend jars..."
  mvn -q -DskipTests package
fi

cleanup() {
  echo
  echo "Stopping services..."
  [[ -n "${AGENT_PID:-}" ]] && kill "$AGENT_PID" 2>/dev/null || true
  [[ -n "${GATEWAY_PID:-}" ]] && kill "$GATEWAY_PID" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

java -jar "$AGENT_JAR" &
AGENT_PID=$!

java -jar "$GATEWAY_JAR" &
GATEWAY_PID=$!

echo "agent-service  : http://localhost:8081"
echo "gateway        : http://localhost:8080"
echo "console        : http://127.0.0.1:5173/?autostart=1"
echo

cd "$ROOT/web-react"
if [[ ! -d node_modules ]]; then
  npm install
fi
npm run dev
