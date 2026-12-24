#!/bin/bash
# Reads our QR codes back with OpenCV. Needs JAVA_HOME and a python with opencv: PYTHON=… test/qr.sh
set -euo pipefail; cd "$(dirname "$0")/.."; W="$(mktemp -d)"; trap 'rm -rf "$W"' EXIT
"$JAVA_HOME/bin/javac" -d "$W" src/com/shalaboka/speedlimit/QrCode.java test/QrCodeTest.java
for text in "http://192.168.43.1:8765/k3x9q2ab" "http://10.0.0.1:8765/zz" "http://192.168.100.200:65535/ABCDEFGHIJKLMNOPQRSTUVWX" a; do
    "$JAVA_HOME/bin/java" -cp "$W" com.shalaboka.speedlimit.QrCodeTest "$text" > "$W/qr.pbm"
    "${PYTHON:-python3}" -c 'import cv2,sys; got=cv2.QRCodeDetector().detectAndDecode(cv2.imread(sys.argv[1]))[0]; assert got==sys.argv[2],(got,sys.argv[2])' "$W/qr.pbm" "$text"
done
echo "qr codes ok"
