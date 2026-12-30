# Control de turnos

App de Android para la sala de atención: sacar turnos por letra, ver quién espera, llamar antes de los 15 minutos y seguir el nivel de servicio. Funciona en varias tablets a la vez y trae una burbuja que queda encima de cualquier app.

**Descargar:** [Turnos.apk](../../releases/download/app/Turnos.apk). Se instala encima de la versión anterior sin perder datos.

## Qué trae
- **Turnos:** teclas por letra con el número que sigue y cuánto decirle al cliente, lista de espera y un botón para llamar al siguiente.
- **Nivel:** % del día, metas del día y del mes, y base si llegas tarde.
- **Historial:** día, mes (igual que el reporte oficial) y año. Se puede corregir cualquier día o el total del mes.
- **Turnito:** la mascota; su cara cambia según cómo va el día.
- **Decoración:** 41 fechas y temporadas de Colombia que se ponen solas o a mano.
- **Ajustes:** burbuja, apariencia, sonido y sincronización entre tablets.

## Colores
Verde, amarillo y rojo hablan del tiempo: hasta 10 min, de 10 a 15 y vencido. Cada letra tiene además su propio color.

## Cómo está hecha
Kotlin con vistas nativas, sin librerías de interfaz. Los datos se guardan en el equipo y, si se une a una oficina, en Firebase Realtime Database.

| Archivo | Qué hace |
|---|---|
| `TurnStore.kt` | Datos, numeración, sincronización y cuentas |
| `MainActivity.kt` | Armazón: pestañas, celular y tablet |
| `TurnsPane`, `LevelPane`, `HistoryPane`, `SettingsPane` | Las cuatro pestañas |
| `BubbleService.kt` | Burbuja flotante |
| `Parts.kt`, `Ui.kt`, `Charts.kt`, `Fx.kt`, `Vida.kt`, `Tema.kt`, `Deco.kt` | Piezas, colores, gráficas y animaciones, temas y decoraciones |

Cada cambio en `main` compila y publica el APK. La rama `v4` además corre las pruebas en emuladores con Android 9, 14 y 15 y guarda capturas.

Tipografía: Barlow, licencia OFL (`licencias/`).
