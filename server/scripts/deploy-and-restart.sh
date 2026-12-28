#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: $0 <staged-plugins-dir>" >&2
  exit 1
fi

STAGED_DIR="$1"
if [[ ! -d "$STAGED_DIR" ]]; then
  echo "Error: staged plugins directory not found: $STAGED_DIR" >&2
  exit 1
fi

shopt -s nullglob
PLUGIN_JARS=("$STAGED_DIR"/*.jar)
shopt -u nullglob

if [[ ${#PLUGIN_JARS[@]} -eq 0 ]]; then
  echo "Error: no plugin JAR files found in $STAGED_DIR" >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
RUNTIME_DIR="${QUQULA_WORLD_RUNTIME_DIR:-$HOME/ququla-world-runtime}"

mkdir -p "$RUNTIME_DIR/data/plugins"
cp "$REPO_ROOT/server/compose.yaml" "$RUNTIME_DIR/compose.yaml"

if [[ ! -f "$RUNTIME_DIR/.env" ]]; then
  if command -v openssl >/dev/null 2>&1; then
    GENERATED_RCON="$(openssl rand -hex 24)"
  else
    GENERATED_RCON="$(set +o pipefail; tr -dc 'a-zA-Z0-9' </dev/urandom | head -c 32)"
  fi

  umask 077
  {
    grep -v '^RCON_PASSWORD=' "$REPO_ROOT/.env.example"
    printf 'RCON_PASSWORD=%s\n' "$GENERATED_RCON"
  } >"$RUNTIME_DIR/.env"
  chmod 600 "$RUNTIME_DIR/.env"
  unset GENERATED_RCON
  echo "Initialized runtime .env with a generated RCON password."
fi

COMPOSE_ARGS=(-f "$RUNTIME_DIR/compose.yaml" --env-file "$RUNTIME_DIR/.env")
NOTICE_SECONDS="${RESTART_NOTICE_SECONDS:-60}"

if ! [[ "$NOTICE_SECONDS" =~ ^[0-9]+$ ]]; then
  echo "Error: RESTART_NOTICE_SECONDS must be a non-negative integer: $NOTICE_SECONDS" >&2
  exit 1
fi
NOTICE_SECONDS=$((10#$NOTICE_SECONDS))

if docker ps -q -f "name=^/ququla-world$" | grep -q .; then
  if (( NOTICE_SECONDS > 0 )); then
    if (( NOTICE_SECONDS == 60 )); then
      NOTICE_MSG="あと1分でサーバーを再起動します。"
    else
      NOTICE_MSG="あと${NOTICE_SECONDS}秒でサーバーを再起動します。"
    fi
    echo "Sending restart notice via RCON (${NOTICE_SECONDS}s countdown)..."
    docker exec ququla-world rcon-cli "say ${NOTICE_MSG}" >/dev/null 2>&1 \
      || echo "Warning: failed to send restart notice via RCON; continuing."
    sleep "$NOTICE_SECONDS"
  fi
  docker exec ququla-world rcon-cli "say サーバーを再起動します。" >/dev/null 2>&1 \
    || echo "Warning: failed to send final restart message via RCON; continuing."
  echo "Stopping existing ququla-world container..."
  docker compose "${COMPOSE_ARGS[@]}" stop
fi

CONFLICT_CONTAINERS="$(docker ps --filter "publish=25565" --format "{{.Names}}" | grep -v '^ququla-world$' || true)"
if [[ -n "$CONFLICT_CONTAINERS" ]]; then
  while IFS= read -r container_name; do
    [[ -z "$container_name" ]] && continue
    echo "Stopping conflicting container on port 25565: $container_name"
    docker stop "$container_name" >/dev/null
  done <<< "$CONFLICT_CONTAINERS"
fi

rm -rf "$RUNTIME_DIR/data/plugins/.paper-remapped"
rm -f "$RUNTIME_DIR/data/plugins/"*.jar

echo "Deploying plugin JARs:"
for jar_path in "${PLUGIN_JARS[@]}"; do
  jar_name="$(basename "$jar_path")"
  cp "$jar_path" "$RUNTIME_DIR/data/plugins/$jar_name"
  echo "  - $jar_name"
done

echo "Starting ququla-world server container..."
docker compose "${COMPOSE_ARGS[@]}" up -d --remove-orphans

STATE="$(docker inspect -f '{{.State.Status}}' ququla-world 2>/dev/null || echo "unknown")"
if [[ "$STATE" != "running" ]]; then
  echo "Error: ququla-world container state is '$STATE'" >&2
  exit 1
fi

echo "Deployment completed successfully (container state: $STATE)."
