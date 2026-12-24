#!/bin/bash
# Publishes the version in VERSION on GitHub, where the app finds it. Usage: ./release.sh "What is new"
# Needs what build.sh needs, plus gh. The signing key stays on this Mac: an app signed with another key
# cannot update the installed one.
set -euo pipefail
cd "$(dirname "$0")"; NOTES="${1:?say what is new}"; read -r CODE NAME < VERSION
[ -z "$(git status --porcelain)" ] || { echo "Commit first"; exit 1; }
git pull -q --rebase origin main # the workflow commits here too
# Ship the newest published speed limits inside the app.
gh release download roads -p roads.bin.gz -p roads.json -D build/roads --clobber
echo "$(python3 -c 'import json;print(json.load(open("build/roads/roads.json"))["sha256"])')  build/roads/roads.bin.gz" | shasum -a 256 -c
gunzip -c build/roads/roads.bin.gz > assets/roads.bin; cp build/roads/roads.json assets/roads.json
./build.sh
FILE="SpeedLimit-$NAME.apk"; mkdir -p dist; cp SpeedLimit.apk "dist/$FILE"
python3 - "$CODE" "$NAME" "$FILE" "$NOTES" "$(shasum -a 256 "dist/$FILE" | cut -d' ' -f1)" <<'PY' > dist/app.json
import json, sys
code, name, file, notes, sha = sys.argv[1:]
print(json.dumps({"versionCode": int(code), "versionName": name, "file": file, "sha256": sha, "notes": notes}, indent=2))
PY
git push origin HEAD
gh release create "v$NAME" "dist/$FILE" dist/app.json --title "Speed Limit $NAME" --notes "$NOTES" --latest
