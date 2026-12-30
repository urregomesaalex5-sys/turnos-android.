run logica 1080x2340 420 off "-e class com.hieloeterno.turnos.LogicaTest"
C="-e class com.hieloeterno.turnos.CapturasTest#recorrido"
if [ "$API" != 28 ]; then run cel 1080x2340 420 off "$C"; else run cel 320x640 160 off "$C"; fi
if [ "$API" = 34 ]; then
  run cel-osc 1080x2340 420 on "$C -e deco off"
  run tab-v 1200x1920 240 off "$C -e muchas si"
  run deco 1080x2340 420 off "-e class com.hieloeterno.turnos.CapturasTest#decoraciones"
  adb shell settings put system font_scale 1.3
  run chico 720x1280 320 off "$C -e deco amor"
  adb shell settings put system font_scale 1.0
else
  run tab-h 1920x1200 240 on "$C -e muchas si -e deco halloween"
fi
