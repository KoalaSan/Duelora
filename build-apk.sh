#!/usr/bin/env bash
set -euo pipefail

P=$(cd "${1:-.}" && pwd)
SDK_JAR=${SDK_JAR:-}
if [ -z "$SDK_JAR" ]; then
  if [ -n "${ANDROID_HOME:-}" ]; then
    SDK_JAR="$ANDROID_HOME/platforms/android-36/android.jar"
  else
    SDK_JAR="$HOME/android-sdk/android-36/android.jar"
  fi
fi
if [ ! -f "$SDK_JAR" ] && [ -f "$HOME/android-sdk/android-36/android.jar" ]; then
  SDK_JAR="$HOME/android-sdk/android-36/android.jar"
fi
KEYDIR=$HOME/.buddy/keys
OUT=$P/build

prop() { [ -f "$P/app.properties" ] && sed -n "s/^$1=//p" "$P/app.properties" | head -1 || true; }
VCODE=$(prop versionCode); VCODE=${VCODE:-1}
VNAME=$(prop versionName); VNAME=${VNAME:-1.0}
MINSDK=$(prop minSdk); MINSDK=${MINSDK:-26}

[ -f "$SDK_JAR" ] || { echo "Android SDK jar missing: $SDK_JAR" >&2; exit 1; }
for tool in javac d8 aapt2 apksigner keytool python3; do
  command -v "$tool" >/dev/null || { echo "$tool is missing from PATH" >&2; exit 1; }
done
[ -f "$P/AndroidManifest.xml" ] || { echo "No AndroidManifest.xml in $P" >&2; exit 1; }

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

RES=()
if [ -d "$P/res" ] && [ -n "$(ls -A "$P/res")" ]; then
  aapt2 compile --dir "$P/res" -o "$OUT/res.zip"
  RES=("$OUT/res.zip")
fi
ASSETS=()
[ -d "$P/assets" ] && ASSETS=(-A "$P/assets")
aapt2 link -I "$SDK_JAR" --manifest "$P/AndroidManifest.xml" \
  --min-sdk-version "$MINSDK" --target-sdk-version 36 \
  --version-code "$VCODE" --version-name "$VNAME" \
  "${ASSETS[@]}" --java "$OUT/gen" -o "$OUT/base.apk" "${RES[@]}"

javac --release 8 -classpath "$SDK_JAR" -Xlint:-options -encoding UTF-8 -nowarn \
  -d "$OUT/classes" $(find "$P/java" "$OUT/gen" -name '*.java')
d8 --release --min-api "$MINSDK" --lib "$SDK_JAR" --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class')

python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" "$OUT/aligned.apk" <<'PY'
import sys, zipfile
src, dex, dst = sys.argv[1:]
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w") as zout:
    entries = [(item, zin.read(item.filename)) for item in zin.infolist()]
    dex_info = zipfile.ZipInfo("classes.dex")
    dex_info.compress_type = zipfile.ZIP_DEFLATED
    entries.append((dex_info, open(dex, "rb").read()))
    for info, data in entries:
        output = zipfile.ZipInfo(info.filename, date_time=info.date_time)
        output.compress_type = info.compress_type
        output.external_attr = info.external_attr
        if output.compress_type == zipfile.ZIP_STORED:
            start = zout.fp.tell() + 30 + len(output.filename.encode())
            output.extra = b"\0" * ((-start) % 4)
        zout.writestr(output, data)
PY

if [ ! -f "$KEYDIR/apps.jks" ]; then
  mkdir -p "$KEYDIR"
  chmod 700 "$KEYDIR"
  head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24 > "$KEYDIR/password"
  chmod 600 "$KEYDIR/password"
  keytool -genkeypair -keystore "$KEYDIR/apps.jks" -alias apps -keyalg RSA \
    -keysize 2048 -validity 10000 -storepass "$(cat "$KEYDIR/password")" \
    -keypass "$(cat "$KEYDIR/password")" -dname "CN=Duelora" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYDIR/apps.jks" --ks-key-alias apps \
  --ks-pass "file:$KEYDIR/password" --out "$OUT/app.apk" "$OUT/aligned.apk"
apksigner verify "$OUT/app.apk"
echo "Built $OUT/app.apk"
