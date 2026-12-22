# Luma

Elige una herramienta de brillo, clima, conducción o fotos.

**[Cómo empezar](#empezar)** · [English](../README.md) · [Contacto](https://github.com/Santiagoc57/LumaBright/issues/new?title=Contacto%20%7C%20Luma) · [![CI](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml/badge.svg)](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml)

**Primera prueba.** Elige un módulo de la tabla. Para probar solo el clima, compila `:clima:assembleDebug` con Gradle e instala el APK de depuración en un teléfono de prueba.

<img src="assets/social-preview.png" width="480" alt="Luma · Android · Four apps">

Luma es una familia de apps Android escritas a mano en Java, con toda la interfaz hecha en código: sin frameworks,
sin anuncios, sin cuentas y sin rastreadores. Cada app hace una sola cosa e intenta hacerla mejor que la que trae el
teléfono. Se compilan y firman en GitHub Actions con cada cambio y se instalan directo en el celular.

| App | Qué hace | Módulo |
| --- | --- | --- |
| ☀️ **Luma Control** | Brillo adaptativo con tu propia curva de lux, más **Luma Panel**: una persiana de notificaciones propia | `app/` ([repo propio](https://github.com/Santiagoc57/LumaPanel)) |
| 🌤 **Luma Clima** | Clima, radar de lluvia, sismos, widget de reloj y alarma, y alarmas con YouTube | `clima/` ([repo propio](https://github.com/Santiagoc57/LumaWeather)) |
| 🚗 **Luma Vía** | Modo manejo: burbuja de velocidad sobre Maps, avisos de fotomultas y registro de viajes | `via/` ([repo propio](https://github.com/Santiagoc57/LumaVia)) |
| 🖼 **Luma Filtro** | Revisa las fotos de WhatsApp con IA en el teléfono y se queda solo con las buenas | `filtro/` ([repo propio](https://github.com/Santiagoc57/LumaPhoto)) |

> [!NOTE]
> Estas apps están hechas para un teléfono (Motorola edge+ 2022 con Android 14) y en español. Funcionan en otros
> teléfonos, pero algunas funciones dependen de esa configuración.

## ☀️ Luma Control

**El problema:** el brillo adaptativo de Android aprende lento, se pasa en la oscuridad y cambia de opinión todo el
tiempo. **Lo que hace Luma:** dibujas la curva una vez (qué tan brillante debe estar la pantalla con cada nivel de
luz) y Luma la sigue con calma.

| Función | Descripción |
| --- | --- |
| **Tu propia curva de lux** | La luz (lux) se filtra y se convierte en porcentaje de brillo con interpolación logarítmica, límite de velocidad y banda muerta, para que nunca parpadee. |
| **Automático o fijo** | Seguir la luz, o mantener un porcentaje dentro de tus límites. Perfiles **dormir** (No molestar + 5 %) y **cine** (vibración + 9 %). |
| **Luma Panel** | Una persiana de notificaciones completa que reemplaza la del sistema: botones rápidos en páginas, brillo, tarjeta grande de música con la portada difuminada, llamadas y notificaciones separadas en **Nuevas** y **Anteriores**, apiladas por ráfagas. |
| **Notificaciones inteligentes** | Deslizar corto para opciones (posponer, silenciar, ocultar), largo para descartar, respuestas sugeridas en español. Las que no se pueden borrar se ocultan dentro de Luma. |
| **Velocidad de YouTube** | Cambia la velocidad de YouTube desde el panel; Luma abre el menú del reproductor por ti. |
| **Widgets** | *Luma Eventos* (hasta tres tarjetas de vidrio con música y velocidad) y un widget de brillo. |
| **Atenuador nocturno** | Una capa negra o ámbar sobre toda la pantalla, para cuando el brillo mínimo todavía es demasiado. |
| **Tarjeta de captura** | Justo después de una captura: recortar, compartir o borrar con un toque. |
| **Luma Audio** | Baja o sube todo el sonido (−30 a +12 dB), por defecto solo con audífonos Bluetooth, para que el volumen más bajo por fin sea bajo. |

El control de brillo no necesita internet ni root. Luma Panel usa el servicio de accesibilidad de Android solo para
dibujar la persiana y pulsar los interruptores que tú tocas.

## 🌤 Luma Clima

| Función | Descripción |
| --- | --- |
| **Próximas 24 horas** | Línea suave de temperatura, íconos y barras de lluvia con probabilidad, deslizando de lado. |
| **Radar de lluvia** | Radar animado (fotogramas de RainViewer sobre un mapa Leaflet) con zoom y línea de tiempo. |
| **Lugares lado a lado** | Guarda lugares y compáralos con una sola consulta a [Open-Meteo](https://open-meteo.com). |
| **Sismos** | Sismos importantes cerca de ti del feed del USGS: los pequeños solo si están muy cerca, los grandes desde más lejos. |
| **Widget de reloj** | Reloj, próxima alarma y clima; se actualiza cada 4 h o al tocarlo. |
| **Alarma con YouTube** | Despiértate con un video: hora, días, enlace, minutos de subida de volumen y volumen final, con botón de prueba. |

Sin cuentas ni claves de API: todas las fuentes son públicas y gratuitas. El clima se comparte con Luma Panel por un
proveedor de contenido que solo pueden leer las apps firmadas con la misma clave.

## 🚗 Luma Vía

| Función | Descripción |
| --- | --- |
| **Arranca solo** | Cuando se conecta el Bluetooth del carro, cuando Android detecta que vas en un vehículo o cuando Maps o Waze empiezan a navegar. |
| **Burbuja de velocidad** | Una burbuja que se arrastra sobre el mapa: tu velocidad en el círculo y el límite de la cámara en una señal roja. |
| **Avisos de fotomultas** | Solo las cámaras **delante de ti y en tu sentido**, del mapa oficial de fotodetección de Medellín (incluido y actualizado cada semana) más las que agregas manejando. |
| **Registro de viajes** | Los últimos 120 viajes y un resumen semanal: km, velocidad media, cámaras y veces por encima del límite. |
| **Widget y botón rápido** | Velocidad y próxima cámara mientras manejas, botón para empezar si no; botón en Ajustes rápidos. |

## 🖼 Luma Filtro

Luma Filtro revisa las fotos y videos que WhatsApp guarda en tu teléfono con IA que corre **en el teléfono**, guarda
las buenas en Google Fotos y manda el resto a una papelera de 30 días. Tiene su propio repositorio con todos los
detalles: **[Santiagoc57/LumaPhoto](https://github.com/Santiagoc57/LumaPhoto)**.

---

## Cómo se construye

```mermaid
flowchart LR
  push["git push"] --> ci["GitHub Actions<br/>JDK 21 · Gradle 8.7"]
  ci --> sign["Firma con la clave fija<br/>(secrets del repo)"]
  sign --> a1["Luma-Control-APK"]
  sign --> a2["Luma-Clima-APK"]
  sign --> a3["Luma-Via-APK"]
  sign --> a4["Luma-Filtro-APK"]
  a1 & a2 & a3 & a4 --> phone["adb install -r<br/>en el teléfono"]
```

Todas las apps se firman con la misma clave, así las actualizaciones se instalan encima de la versión anterior y
las apps pueden compartir datos entre sí (por ejemplo, el clima en el panel).

## Empezar

### Descargar una versión

Abre la última ejecución de [Compilar APK](https://github.com/Santiagoc57/LumaBright/actions/workflows/apk.yml),
descarga el artefacto de la app que quieras e instala el `.apk` (permite instalar desde esa fuente cuando Android lo
pida).

### Compilarla tú

Necesitas JDK 17+, el SDK de Android 34 y Gradle 8.7.

```bash
git clone https://github.com/Santiagoc57/LumaBright.git
cd LumaBright
gradle :app:assembleDebug      # Luma Control  → app/build/outputs/apk/debug/
gradle :clima:assembleDebug    # Luma Clima
gradle :via:assembleDebug      # Luma Vía
gradle :filtro:assembleDebug   # Luma Filtro
```

Sin los secrets de firma, los APK se firman con tu clave de depuración local; sirve para probarlos.

### Primera vez

- **Luma Control:** concede *Modificar ajustes del sistema*, toca **Activar control** y elige Automático o Fijo.
  Para el panel, activa *Luma Panel* en Ajustes › Accesibilidad.
- **Motorola y otros teléfonos que cierran apps en segundo plano:** Ajustes › Aplicaciones › Luma Control ›
  Batería › *Sin restricciones*.
- **Detener** restaura el modo de brillo anterior. Si Android cierra la app de golpe, usa *Recuperar brillo
  automático*.

## Estructura

```text
app/      Luma Control + Luma Panel + Luma Audio (servicio de accesibilidad, widgets, servicio de brillo)
clima/    Luma Clima (clima, radar, sismos, alarmas, widget de reloj)
via/      Luma Vía (modo manejo, burbuja de velocidad, cámaras, viajes)
filtro/   Luma Filtro (revisión de fotos con IA en el teléfono)
.github/  workflow que compila y firma los cuatro APK
```

## Límites

- El brillo es el ajuste global de Android: apps con brillo de ventana propio, video HDR o el procesamiento de
  pantalla del fabricante pueden ignorarlo.
- Algunas funciones del panel pulsan interruptores del sistema por accesibilidad; otra capa de Android puede
  necesitar ajustes.

## Créditos

- La separación *Nuevas / Anteriores*, las pilas y la píldora «en curso» de Luma Panel se inspiran en
  [Chronotif](https://github.com/nagarete/chronotif) de nagarete (GPL-3.0). No se copió código.
- Clima: [Open-Meteo](https://open-meteo.com) · Radar: [RainViewer](https://www.rainviewer.com) · Sismos:
  [USGS](https://earthquake.usgs.gov) · Cámaras: mapa público de fotodetección de Medellín (SIMM).

## Contacto y colaboración

¿Te interesa Luma o quieres colaborar? [No dudes en contactarme por GitHub](https://github.com/Santiagoc57/LumaBright/issues/new?title=Contacto%20%7C%20Luma).

[Reporta un error](https://github.com/Santiagoc57/LumaBright/issues/new?template=bug.md) o [propón una mejora](https://github.com/Santiagoc57/LumaBright/issues/new?template=feature.md). Para empezar, prueba la guía y envía una corrección con el paso que te generó dudas.

Los reportes son públicos. Omite datos personales y credenciales. Si te resultó útil, puedes dejar una estrella o [ver mis otros proyectos](https://github.com/Santiagoc57?tab=repositories).
