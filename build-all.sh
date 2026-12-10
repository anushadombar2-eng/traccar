#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$ROOT_DIR/backend"
FRONTEND_DIR="$ROOT_DIR/frontend"
DIST_DIR="$ROOT_DIR/dist"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$ROOT_DIR/.gradle-user}"

for command in java node npm; do
  if ! command -v "$command" >/dev/null 2>&1; then
    echo "Required command not found: $command" >&2
    exit 1
  fi
done

NODE_MAJOR="$(node --version | sed -E 's/^v([0-9]+).*/\1/')"
if [ "$NODE_MAJOR" -lt 22 ]; then
  echo "Node.js 22 or newer is required. Current version: $(node --version)" >&2
  exit 1
fi

JAVA_MAJOR="$(java -version 2>&1 | awk -F '"' '/version/ {print $2}' | cut -d. -f1)"
if [ "$JAVA_MAJOR" != "21" ]; then
  echo "Traccar requires Java 21. Current Java major version: ${JAVA_MAJOR:-unknown}" >&2
  echo "Set JAVA_HOME to a Java 21 installation, or build with: docker compose build" >&2
  exit 1
fi

echo "==> Building Traccar backend"
cd "$BACKEND_DIR"
./gradlew clean assemble --no-daemon

echo "==> Building fleet management frontend"
cd "$FRONTEND_DIR"
npm ci
npm run build

echo "==> Assembling runnable distribution"
rm -rf "$DIST_DIR"
mkdir -p "$DIST_DIR/conf" "$DIST_DIR/web" "$DIST_DIR/data" "$DIST_DIR/logs"
cp "$BACKEND_DIR/target/tracker-server.jar" "$DIST_DIR/"
cp -R "$BACKEND_DIR/target/lib" "$DIST_DIR/"
cp -R "$BACKEND_DIR/schema" "$DIST_DIR/"
cp -R "$BACKEND_DIR/templates" "$DIST_DIR/"
cp -R "$FRONTEND_DIR/build/." "$DIST_DIR/web/"
cp "$ROOT_DIR/config/traccar.xml" "$DIST_DIR/conf/"

cat > "$DIST_DIR/start.sh" <<'EOF'
#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p data logs media
exec java -XX:+ExitOnOutOfMemoryError -jar tracker-server.jar conf/traccar.xml
EOF
chmod +x "$DIST_DIR/start.sh"

cat > "$DIST_DIR/start.bat" <<'EOF'
@echo off
cd /d "%~dp0"
if not exist data mkdir data
if not exist logs mkdir logs
if not exist media mkdir media
java -XX:+ExitOnOutOfMemoryError -jar tracker-server.jar conf/traccar.xml
EOF

echo ""
echo "Build complete: $DIST_DIR"
echo "Start locally: cd "$DIST_DIR" && ./start.sh"
echo "Open: http://localhost:8082"