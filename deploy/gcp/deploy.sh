#!/usr/bin/env bash
# Deploys the factoryHub demo / UAT to one GCP spot VM (D-74). Run from the repo root in Git Bash or any Unix shell
# with the gcloud CLI signed in:
#
#   deploy/gcp/deploy.sh create   reserve the static IP, open ports 80/443, create the spot VM (once)
#   deploy/gcp/deploy.sh push     copy the current working tree to the VM, then build and (re)start the stack
#   deploy/gcp/deploy.sh start    start the VM again after Google preempted (stopped) it
#   deploy/gcp/deploy.sh stop     stop the VM (no compute charges; disk and IP are still billed)
#   deploy/gcp/deploy.sh status   VM state and the app URL
#   deploy/gcp/deploy.sh mail     fake emails and SMS of the last 24 hours (sign-in codes, links)
#   deploy/gcp/deploy.sh email    switch email to Brevo SMTP: asks for the SMTP key and sender, stores them on the VM
#   deploy/gcp/deploy.sh ssh      open a shell on the VM
#
# Settings can be overridden with environment variables of the same name.
set -euo pipefail
PROJECT=${PROJECT:-$(gcloud config get-value project 2>/dev/null)}
REGION=${REGION:-asia-south1}
ZONE=${ZONE:-asia-south1-a}
NAME=${NAME:-factoryhub-demo}
MACHINE=${MACHINE:-e2-standard-4}
DISK_GB=${DISK_GB:-30}
TAG=factoryhub-demo
IP_NAME=${NAME}-ip
G="gcloud --project=${PROJECT} --quiet"

ip() { $G compute addresses describe "$IP_NAME" --region "$REGION" --format='value(address)'; }
remote() { $G compute ssh "$NAME" --zone "$ZONE" --command "$1"; }

case "${1:-}" in
  create)
    $G compute addresses describe "$IP_NAME" --region "$REGION" >/dev/null 2>&1 \
      || $G compute addresses create "$IP_NAME" --region "$REGION"
    $G compute firewall-rules describe "${NAME}-web" >/dev/null 2>&1 \
      || $G compute firewall-rules create "${NAME}-web" --network default --direction INGRESS \
           --allow tcp:80,tcp:443,udp:443 --target-tags "$TAG" --source-ranges 0.0.0.0/0
    $G compute instances describe "$NAME" --zone "$ZONE" >/dev/null 2>&1 \
      || $G compute instances create "$NAME" --zone "$ZONE" --machine-type "$MACHINE" \
           --provisioning-model SPOT --instance-termination-action STOP \
           --image-family debian-12 --image-project debian-cloud \
           --boot-disk-size "${DISK_GB}GB" --boot-disk-type pd-balanced \
           --address "$(ip)" --tags "$TAG" --labels app=factoryhub,env=demo
    echo "VM ready at $(ip). Next: deploy/gcp/deploy.sh push"
    ;;
  push)
    cd "$(git rev-parse --show-toplevel)"
    archive=$(mktemp -d)/factoryhub.tgz
    # The working tree as it is (committed or not), without build output, dependencies or local secrets.
    tar --exclude='node_modules' --exclude='dist' --exclude='coverage' --exclude='build' --exclude='.gradle' \
        --exclude='.env' --exclude='.env.*' --exclude='*.log' \
        -czf "$archive" backend frontend deploy/gcp
    $G compute scp "$archive" "${NAME}:/tmp/factoryhub.tgz" --zone "$ZONE"
    remote "sudo mkdir -p /opt/factoryhub && cd /opt/factoryhub \
      && sudo find . -mindepth 1 -maxdepth 1 ! -name deploy -exec rm -rf {} + \
      && sudo tar -xzf /tmp/factoryhub.tgz --no-same-owner \
      && sudo find deploy/gcp -maxdepth 1 -type f -exec sed -i 's/\r$//' {} + \
      && sudo bash deploy/gcp/setup-vm.sh"
    ;;
  start)  $G compute instances start "$NAME" --zone "$ZONE" ;;
  stop)   $G compute instances stop "$NAME" --zone "$ZONE" ;;
  status)
    $G compute instances describe "$NAME" --zone "$ZONE" --format='value(status)'
    echo "https://$(ip | tr . -).sslip.io"
    ;;
  mail)   remote "sudo fh-mail ${2:-24} ${3:-}" ;;
  email)
    # The key is read without echo and copied to the VM in a temporary file (only readable by you, deleted at once on
    # both sides): it never lands in the repository, the shell history or a command line. On the VM it is kept only in
    # /opt/factoryhub/deploy/gcp/.env (root only). (gcloud on Windows does not pass piped input over SSH.)
    read -rp "SMTP login (empty keeps current): " login
    read -rsp "SMTP key (Brevo: SMTP & API > SMTP keys > Generate; input is hidden; empty keeps current): " key; echo
    [ -n "$key" ] && echo "  key received (${#key} characters)"
    read -rp "Sender address (verified in Brevo; empty keeps current): " from
    read -rp "Send all email to one test inbox instead (empty keeps current, '-' = clear): " redirect
    values=$(mktemp); chmod 600 "$values"; trap 'rm -f "$values"' EXIT
    {
      echo "EMAIL_PROVIDER=smtp"
      [ -n "$login" ] && echo "SMTP_USERNAME=$login"
      [ -n "$key" ] && echo "SMTP_PASSWORD=$key"
      [ -n "$from" ] && echo "EMAIL_FROM=$from"
      [ "$redirect" = "-" ] && echo "EMAIL_REDIRECT_TO="
      [ -n "$redirect" ] && [ "$redirect" != "-" ] && echo "EMAIL_REDIRECT_TO=$redirect"
      true
    } > "$values"
    $G compute scp "$values" "${NAME}:/tmp/fh-email.env" --zone "$ZONE" >/dev/null
    rm -f "$values"
    remote "sudo bash /opt/factoryhub/deploy/gcp/set-email.sh /tmp/fh-email.env"
    ;;
  ssh)    $G compute ssh "$NAME" --zone "$ZONE" ;;
  *)      sed -n '2,15p' "$0"; exit 1 ;;
esac
