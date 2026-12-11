# Turnos — app Android con burbuja flotante

App para manejar turnos por letra (T, F, C, G, Q…) con hora de generación y de llamado,
límite de espera de 15 minutos y una **burbuja flotante** que queda encima de cualquier app
(Chrome, el aplicativo de turnos, etc.).

Hecha en Kotlin, sin librerías externas. Mínimo Android 8.0.

## Qué hace

**Pantalla principal**
- Teclas de letras: un toque genera el siguiente turno (T12, T13…).
- Editar letras: añadir letras nuevas; mantener presionada una letra para quitarla.
- "¿En qué turno vamos?": eliges la letra y el último número que salió; sigue desde ahí.
- En espera: hora de generación, tiempo esperando, barra hasta 15 min (verde, amarillo, rojo), Llamar y ×.
- Llamar siguiente, Llamados (con hora de llamado y cuánto esperó), Limpiar, Nuevo día.
- Deshacer después de cada acción.
- **Nivel de servicio** como en el reporte: turnos con espera de 15 min o menos ÷ total de turnos,
  con el conteo por rangos (≤5, 5–10, 10–15, más de 15). Si llegas tarde, pones cuántos turnos lleva
  la oficina y su %, y desde ahí sigue calculando solo. También se ve en la pestaña Espera de la burbuja.

**Burbuja flotante**
- Círculo rojo con el número de turnos en espera; anillo amarillo si alguien pasó los 15 min.
- Se arrastra y se pega al borde.
- Al tocarla: pestaña **Generar** (letras para sacar turno) y pestaña **Espera** (tiempos y botón Llamar).
- Se quita desde la app o desde la notificación ("Quitar burbuja").

## Cómo sacar el APK

### Opción A — GitHub (sin instalar nada en el PC)
1. Crea un repositorio nuevo en GitHub y sube esta carpeta tal cual (incluida `.github`).
2. Ve a la pestaña **Actions**: se compila solo (unos 4–6 minutos).
3. Abre la ejecución terminada y descarga **Turnos-apk** (viene en un .zip con `app-debug.apk`).

Desde la terminal, con `gh` instalado:
```bash
cd TurnosAndroid
git init && git add . && git commit -m "App de turnos"
gh repo create turnos-android --private --source . --push
```

### Opción B — Android Studio
1. Abre la carpeta `TurnosAndroid` en Android Studio.
2. Espera a que sincronice y dale **Build → Build APK(s)**.
3. El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Instalar en el celular
1. Pasa el `app-debug.apk` al celular y ábrelo.
2. Permite "Instalar apps desconocidas" para el navegador o el gestor de archivos que uses.
3. Abre **Turnos** → **Activar burbuja flotante** → activa **Mostrar sobre otras apps** para Turnos → vuelve a la app.
4. Si pide permiso de notificaciones, acéptalo (la notificación es la que mantiene viva la burbuja).

Si el celular cierra la burbuja sola después de un rato, quita la optimización de batería para Turnos
(Ajustes → Apps → Turnos → Batería → Sin restricciones).

---

## Encuestas (app aparte)

En la carpeta `encuestas/` está la app **Encuestas** (estilo Sentinel). Usa la misma base y el mismo código de oficina que Turnos:
cuando se llama un turno, le llega el aviso y ahí se marca si se hizo la encuesta (Feliz, Medio, Bravo o Cliente se niega) y el módulo.
Se compila sola con `.github/workflows/build-encuestas.yml`; el APK queda en
`https://github.com/<usuario>/<repo>/releases/download/encuestas/Encuestas.apk`.
