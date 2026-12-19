#!/usr/bin/env bash
# Falla si la APK pide un permiso que no está en la lista. Uso: revisar-permisos.sh app.apk
set -euo pipefail
apk="$1"
aapt2=$(ls -d "${ANDROID_HOME:-$HOME/android-sdk}"/build-tools/* | sort -V | tail -1)/aapt2
permitidos="android.permission.INTERNET
android.permission.RECORD_AUDIO
android.permission.ACCESS_COARSE_LOCATION
io.github.l3o024.lisa.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
pedidos=$("$aapt2" dump permissions "$apk" | sed -n "s/^uses-permission: name='\([^']*\)'.*/\1/p" | sort -u)
echo "Permisos de la APK:"; echo "$pedidos"
extra=$(comm -23 <(echo "$pedidos") <(echo "$permitidos" | sort -u))
if [ -n "$extra" ]; then echo "ERROR: permisos no permitidos:"; echo "$extra"; exit 1; fi
echo "OK: solo los permisos permitidos."
