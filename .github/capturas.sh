#!/bin/bash
# Prueba la app en un Android de verdad (emulador) y saca capturas en varios tamaños.
P=com.hieloeterno.turnos
adb shell settings put global sysui_demo_allowed 1
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell appops set $P SYSTEM_ALERT_WINDOW allow
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell mkdir -p /sdcard/caps
adb shell setprop persist.sys.timezone America/Bogota
adb logcat -c
run() { # nombre tamaño densidad oscuro clases
  adb shell wm size $2; adb shell wm density $3; sleep 3
  adb shell am instrument -w -e pre $1 -e dark $4 $5  $P.test/androidx.test.runner.AndroidJUnitRunner | tee -a prueba.txt
}
. .github/tamanos.sh
adb pull /sdcard/caps caps
adb logcat -d | grep -E "AndroidRuntime|FATAL|StrictMode" | head -80 > caps/errores.txt
cp prueba.txt caps/
! grep -qE "FAILURES|Process crashed|INSTRUMENTATION_FAILED" prueba.txt
