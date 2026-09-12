#!/usr/bin/env bash
set -euo pipefail

KEYSTORE_FILE="${1:-release.jks}"
ALIAS="${2:-filewise}"

if [ -f "$KEYSTORE_FILE" ]; then
    echo "Keystore $KEYSTORE_FILE already exists! Refusing to overwrite."
    exit 0
fi

echo "================================================================"
echo "Generating personal release RSA-4096 keystore for FileWise..."
echo "Keystore file: $KEYSTORE_FILE"
echo "Key alias:     $ALIAS"
echo "================================================================"

keytool -genkeypair -v \
  -keystore "$KEYSTORE_FILE" \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storetype PKCS12

echo ""
echo "Keystore created successfully at: $KEYSTORE_FILE"
echo "Next step: copy keystore.properties.example to keystore.properties"
echo "and set storeFile=$KEYSTORE_FILE, storePassword, and keyPassword."
