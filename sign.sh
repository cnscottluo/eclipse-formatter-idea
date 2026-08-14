#!/usr/bin/env bash

set -euo pipefail

cleanup() {
    unset SIGNING_PASSWORD CERTIFICATE_CHAIN PRIVATE_KEY PRIVATE_KEY_PASSWORD
}
trap cleanup EXIT

IFS= read -r -s -p "Private key password: " SIGNING_PASSWORD
printf '\n'

export CERTIFICATE_CHAIN="$(<.signing/certificate-chain.pem)"
export PRIVATE_KEY="$(<.signing/private.pem)"
export PRIVATE_KEY_PASSWORD="$SIGNING_PASSWORD"

./gradlew --no-daemon signPlugin
