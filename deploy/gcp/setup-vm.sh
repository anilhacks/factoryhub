#!/usr/bin/env bash
# Prepares the VM and starts (or updates) the factoryHub demo stack (D-74). Safe to re-run.
# Run as root on the VM from /opt/factoryhub:  sudo bash deploy/gcp/setup-vm.sh
set -euo pipefail
cd "$(dirname "$0")"
HERE=$(pwd)

# 1. Docker Engine and the compose plugin, from Docker's apt repository (Debian 12).
if ! command -v docker >/dev/null || ! docker compose version >/dev/null 2>&1; then
  apt-get update -q
  apt-get install -y -q ca-certificates curl gnupg openssl
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
    > /etc/apt/sources.list.d/docker.list
  apt-get update -q
  apt-get install -y -q docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
  systemctl enable --now docker
fi

# 2. Swap, so the Gradle and npm builds don't run out of memory next to the running stack.
if ! swapon --show | grep -q /swapfile; then
  fallocate -l 4G /swapfile && chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q /swapfile /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi

# 3. Settings and secrets, generated once and kept on the VM only (readable by root).
if [ ! -f .env ]; then
  IP=$(curl -fsS -H 'Metadata-Flavor: Google' \
    http://metadata.google.internal/computeMetadata/v1/instance/network-interfaces/0/access-configs/0/external-ip)
  HOST="${IP//./-}.sslip.io"
  secret() { openssl rand -hex 24; }
  umask 077
  cat > .env <<ENV
APP_HOST=${HOST}
FILES_HOST=files.${HOST}
POSTGRES_PASSWORD=$(secret)
DB_PASSWORD=$(secret)
STORAGE_ACCESS_KEY=fh$(openssl rand -hex 8)
STORAGE_SECRET_KEY=$(secret)
ENCRYPTION_KEY=$(openssl rand -base64 32)
BOOTSTRAP_ADMIN_EMAIL=admin@factoryhub.local
ENV
  echo "Created ${HERE}/.env for https://${HOST}"
fi

# 4. fh-mail: show the fake emails and SMS (sign-in codes, registration links) from the API log.
install -m 0755 fh-mail /usr/local/bin/fh-mail

# 5. Build and start. Containers restart by themselves when the VM starts again after a preemption.
docker compose up -d --build --remove-orphans
docker image prune -f >/dev/null
. ./.env
echo "factoryHub demo: https://${APP_HOST}"
