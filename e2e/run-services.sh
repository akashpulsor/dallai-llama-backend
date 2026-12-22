#!/usr/bin/env bash
# Runs pre-production-service (:8182) and post-production-service (:8181) against the local e2e
# stack (docker-compose.e2e.yml), with Razorpay stood in (profile e2e) and the card video recorded
# from the local website (npm run dev on :5173). Logs: e2e/logs/*.log. Stop: kill the printed pids.
# Usage: e2e/run-services.sh [pre|post]  (no argument: both)
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p e2e/logs

common=(
  KAFKA_BOOTSTRAP_SERVERS=localhost:9092 REDIS_HOST=localhost REDIS_PORT=6379
  DB_HOST=localhost DB_PORT=5432 DB_PASSWORD=e2e SPRING_FLYWAY_ENABLED=true
  MINIO_ENDPOINT=http://localhost:9000 MINIO_PUBLIC_URL=http://localhost:9000
  MINIO_ACCESS_KEY=e2eadmin MINIO_SECRET_KEY=e2eadmin-secret
  CORS_ALLOWED_ORIGINS="http://localhost:5173,http://127.0.0.1:5173"
  SPRING_PROFILES_ACTIVE=e2e
)

which="${1:-both}"

if [[ $which != post ]]; then
env "${common[@]}" SERVER_PORT=8182 DB_NAME=pre_production_db DB_USERNAME=pre_production_user \
  INVITATION_CARD_VIDEO_PAGE_URL="http://localhost:5173/w/_render?t=" \
  java -jar pre-production-service/target/pre-production-service-*.jar > e2e/logs/pre-production.log 2>&1 &
echo "pre-production pid $!"
fi

if [[ $which != pre ]]; then
env "${common[@]}" SERVER_PORT=8181 DB_NAME=post_production_db DB_USERNAME=post_production_user \
  CHROME_BIN="C:/Program Files/Google/Chrome/Application/chrome.exe" \
  PRE_PRODUCTION_SERVICE_BASE_URL=http://localhost:8182 \
  java -jar post-production-service/target/post-production-service-*.jar > e2e/logs/post-production.log 2>&1 &
echo "post-production pid $!"
fi
