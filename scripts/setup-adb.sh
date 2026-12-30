#!/usr/bin/env bash
# Memberi izin JagaTV lewat ADB tanpa menghapus layanan aksesibilitas lain.
# Pemakaian: ./scripts/setup-adb.sh [serial, mis. 192.168.0.179:5555]
set -euo pipefail

PKG="com.mughni.jagatv"
DEV="${1:-192.168.0.179:5555}"
ADB=(adb -s "$DEV")

adb connect "$DEV" >/dev/null 2>&1 || true
STATE="$("${ADB[@]}" get-state 2>/dev/null | tr -d '\r')"
if [ "$STATE" != "device" ]; then
  echo "Perangkat $DEV belum authorized/terhubung (state: ${STATE:-none})." >&2
  echo "Pastikan ADB debugging aktif dan dialog 'Allow USB debugging' sudah di-ACC." >&2
  exit 1
fi

echo "[1/5] Memberi izin Usage Access + Overlay..."
"${ADB[@]}" shell appops set "$PKG" GET_USAGE_STATS allow
"${ADB[@]}" shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow

echo "[2/5] Mengaktifkan admin perangkat (untuk sleep)..."
"${ADB[@]}" shell dpm set-active-admin "$PKG/.GuardDeviceAdminReceiver" >/dev/null 2>&1 || true

echo "[3/5] Menambahkan layanan aksesibilitas JagaTV tanpa menghapus yang lain..."
CUR="$("${ADB[@]}" shell settings get secure enabled_accessibility_services | tr -d '\r')"
COMP="$PKG/com.mughni.jagatv.GuardAccessibilityService"
case "$CUR" in
  *"$COMP"*) NEW="$CUR" ;;
  ""|"null") NEW="$COMP" ;;
  *) NEW="$CUR:$COMP" ;;
esac
"${ADB[@]}" shell settings put secure enabled_accessibility_services "$NEW"
"${ADB[@]}" shell settings put secure accessibility_enabled 1

echo "[4/5] Membuka JagaTV..."
"${ADB[@]}" shell am start -n "$PKG/.MainActivity" >/dev/null 2>&1 || true

echo "[5/5] Selesai."
echo "Aksesibilitas aktif: $NEW"
echo "Buat PIN di layar TV, atur aturan, lalu tekan 'Aktifkan Perlindungan'."
