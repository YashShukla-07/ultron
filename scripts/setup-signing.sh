#!/bin/bash
# setup-signing.sh - create the stable self-signed CODE-SIGNING identity Vyom is
# signed with, so macOS TCC grants (Screen Recording, etc.) survive rebuilds.
#
# Ad-hoc signatures change the app's code hash on every build, which makes macOS
# treat each rebuild as a new app and drop previously-granted permissions. A fixed
# self-signed certificate keeps the app's designated requirement constant, so a
# permission granted once persists across all future rebuilds.
#
# This does NOT touch the system trust store, Gatekeeper, or SIP. It only creates a
# dedicated login-level keychain holding one self-signed code-signing cert, used by
# package.sh. Run it once (or again if the keychain is ever deleted).
set -e

KC="$HOME/Library/Keychains/vyom-signing.keychain-db"
KCPW="vyom-local-signing"
CN="Vyom Local Signing"
WORK="$(mktemp -d)"

echo "==> (re)create dedicated signing keychain"
security delete-keychain "$KC" 2>/dev/null || true
security create-keychain -p "$KCPW" "$KC"
security set-keychain-settings "$KC"          # no auto-lock timeout
security unlock-keychain -p "$KCPW" "$KC"

echo "==> generate self-signed code-signing certificate (system LibreSSL)"
cat > "$WORK/cfg" <<EOF
[req]
distinguished_name = dn
x509_extensions = v3ext
prompt = no
[dn]
CN = $CN
O = Vyom Local
[v3ext]
basicConstraints = critical,CA:FALSE
keyUsage = critical,digitalSignature
extendedKeyUsage = critical,codeSigning
EOF
/usr/bin/openssl req -x509 -newkey rsa:2048 -sha256 -nodes \
  -keyout "$WORK/key.pem" -out "$WORK/cert.pem" -days 3650 -config "$WORK/cfg"
/usr/bin/openssl pkcs12 -export -inkey "$WORK/key.pem" -in "$WORK/cert.pem" \
  -name "$CN" -out "$WORK/id.p12" -passout pass:tmp

echo "==> import + allow codesign to use the key without prompting"
security import "$WORK/id.p12" -k "$KC" -P tmp -A -T /usr/bin/codesign
security set-key-partition-list -S apple-tool:,apple:,codesign: -s -k "$KCPW" "$KC" >/dev/null 2>&1

rm -rf "$WORK"
echo "==> done. codesigning identity:"
security find-identity -p codesigning "$KC" | grep "$CN" || true
echo "   package.sh will now sign Vyom with '$CN'."
