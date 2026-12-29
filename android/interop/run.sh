#!/usr/bin/env bash
# Checks that the app's engine and the original pass with gpg can work on the same store.
# Uses its own temporary keys and stores. Needs bash, git, gpg and a JDK.
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew -q :core:testClasses :core:writeTestClasspath
CLASSPATH_FILE=core/build/test-classpath.txt
PASS="$(cd .. && pwd)/src/password-store.sh"
WORK="$(mktemp -d)"
umask 077
export GNUPGHOME="$WORK/gnupg" PASSWORD_STORE_DIR="$WORK/store"
export PASSWORD_STORE_GPG_OPTS="--pinentry-mode loopback --passphrase test --trust-model always"
export GIT_CONFIG_GLOBAL="$WORK/gitconfig" GIT_CONFIG_NOSYSTEM=1
trap 'gpgconf --kill gpg-agent || true; rm -rf "$WORK"' EXIT
mkdir "$GNUPGHOME"
chmod 700 "$GNUPGHOME" 2> /dev/null || true # not possible on all Windows drives
git config --global user.name Tester
git config --global user.email tester@example.org
git config --global init.defaultBranch master

native() { if command -v cygpath > /dev/null; then cygpath -m "$1"; else echo "$1"; fi; }
app() {
  "${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$(cat $CLASSPATH_FILE)" dev.newandroidpass.core.InteropKt \
    "$1" "$(native "$PASSWORD_STORE_DIR")" "$(native "$WORK/$2")" "$(native "$WORK/$3")"
}
pass() { bash "$PASS" "$@"; }
expect() {
  local actual
  actual="$(pass show "$1")"
  [[ $actual == "$2" ]] || { echo "FAILED $1: expected <$2>, got <$actual>"; exit 1; }
  echo "ok: pass reads $1"
}
clean() {
  git -C "$PASSWORD_STORE_DIR" fsck --strict
  [[ -z $(git -C "$PASSWORD_STORE_DIR" status --porcelain) ]] || { echo "FAILED: not clean"; exit 1; }
  echo "ok: git agrees that the store is clean"
}

for kind in "ed25519 cert,sign cv25519" "rsa2048 cert,sign rsa2048"; do
  read -r primary usage subkey <<< "$kind"
  echo "== store made by pass, gpg key $primary"
  rm -rf "$PASSWORD_STORE_DIR"
  id="$primary@example.org"
  gpg --quiet --batch --pinentry-mode loopback --passphrase test --quick-gen-key "$id" "$primary" "$usage" never
  fpr="$(gpg --list-keys --with-colons "$id" | awk -F: '$1 == "fpr" { print $10; exit }')"
  gpg --quiet --batch --pinentry-mode loopback --passphrase test --quick-add-key "$fpr" "$subkey" encr never
  gpg --quiet --batch --pinentry-mode loopback --passphrase test --export-secret-keys "$fpr" > "$WORK/$primary.key"
  { pass init "$id" && pass git init; } > /dev/null
  echo first | pass insert -m Web/one > /dev/null
  printf 'second\nusername: me\nurl: https://example.org\n' | pass insert -m Web/many > /dev/null
  echo x | pass insert -m Web/remove > /dev/null
  app edit "keys-$primary" "$primary.key"
  expect App/new $'made in the app ü\nnote: x'
  expect Web/one changed
  expect Moved/many $'second\nusername: me\nurl: https://example.org'
  if pass show Web/remove 2> /dev/null; then echo "FAILED: not removed"; exit 1; fi
  clean
  git -C "$PASSWORD_STORE_DIR" log --format='   %s'
done

echo "== store and key made by the app"
rm -rf "$PASSWORD_STORE_DIR"
app create keys-app app.key
gpg --quiet --batch --pinentry-mode loopback --passphrase test --import "$WORK/app.key"
expect a/b "from the app"
echo "from pass" | pass insert -m pass/entry > /dev/null
app reread keys-app app.key
clean
echo "ALL OK"
