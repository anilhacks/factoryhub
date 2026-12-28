#!/usr/bin/env bash
# Applies the email settings `deploy.sh email` copied to the VM (D-76), then restarts the API. Run as root.
set -euo pipefail
IN=$1
trap 'rm -f "$IN"' EXIT
cd /opt/factoryhub/deploy/gcp
umask 077
sed -i 's/\r$//' "$IN"
while IFS= read -r line || [ -n "$line" ]; do
  [ -z "$line" ] && continue
  key=${line%%=*}
  grep -v "^${key}=" .env > .env.new || true
  printf '%s\n' "$line" >> .env.new
  mv .env.new .env
done < "$IN"
chmod 600 .env
missing=""
grep -q '^SMTP_USERNAME=.' .env || missing="$missing SMTP login,"
grep -q '^SMTP_PASSWORD=.' .env || missing="$missing SMTP key,"
grep -q '^EMAIL_FROM=.' .env || missing="$missing sender address,"
if [ -n "$missing" ]; then
  echo "Saved, but still missing:${missing%,}. Email stays off (log only) until all are set; run deploy.sh email again."
  sed -i 's/^EMAIL_PROVIDER=.*/EMAIL_PROVIDER=fake/' .env
fi
docker compose up -d api >/dev/null 2>&1
grep -q '^EMAIL_PROVIDER=smtp' .env && echo "Email now goes through SMTP as $(grep '^EMAIL_FROM=' .env | cut -d= -f2-)." \
  && echo "Redirect: $(grep '^EMAIL_REDIRECT_TO=' .env | cut -d= -f2- || true)" && echo "Check with: deploy/gcp/deploy.sh mail 1"
exit 0
