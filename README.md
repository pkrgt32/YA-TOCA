# Ya Toca

App de Android con recordatorios para personas con TDAH. Avisa de medicamentos, pagos, compras, tomar agua
y cosas por hacer, y **vuelve a preguntar hasta que contestes**.

## Cómo funciona

- Al tocar la hora suena y pregunta «¿Ya lo hiciste?», con tres botones: **Ya lo hice**, **En 10 min** y **Hoy no**.
- Si no contestas, insiste cada 5 minutos (se puede cambiar) y, tras una hora, cada 15.
- De noche descansa lo que lleve más de una hora sin respuesta y vuelve al despertar (se puede apagar).
- «Hoy no» en pagos mensuales y cosas de una sola vez significa «pregúntame mañana», para que no se pierdan.
- Lo que se repite varias veces al día, como el agua, deja de preguntar 30 minutos después de la última hora del día.
- Muestra a qué hora hiciste cada cosa hoy, para no dudar si ya tomaste la pastilla.
- Cubre toda la pantalla aunque uses otra app o el teléfono esté bloqueado (se apaga en Ajustes).
- «Varias veces al día» puede ser cada cierto tiempo (el que escribas, desde 5 minutos) o a horas exactas.
- **Después de otro:** al marcar la pastilla A como hecha, avisa de la B tras la espera que elijas (por ejemplo, 15 min).
- **Desde que lo tomo:** cuenta la espera desde la hora real en que contestaste, no desde una hora fija.
- Seis sonidos para elegir, los tonos del teléfono o un audio propio.
- **Empezar desde ahora:** en lo que cuenta tiempo, reinicia la espera en este momento; al día siguiente vuelve a su horario.
- Cada recordatorio puede tener su color.
- Funciona sin internet y sin cuenta. Los datos no salen del teléfono.

## Sonido en No molestar

La app reproduce su propio sonido con el volumen de **alarma**, como un despertador, así que se oye con el teléfono en silencio y en No molestar. Android no deja
que ninguna app suene en «silencio total» ni si las alarmas están excluidas de No molestar; la app lo detecta y avisa.

## Para programadores

Kotlin y Jetpack Compose. Requiere JDK 17 o posterior y el SDK de Android 36.

```bash
./gradlew testDebugUnitTest
```

```bash
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`.

| Archivo | Qué hace |
|---|---|
| `Motor.kt` | Reglas de cuándo toca y cuándo insistir, sin depender de Android |
| `Centro.kt` | Guarda los datos y programa la siguiente alarma |
| `Avisos.kt` | Notificación, sonido y revisión de permisos |
| `Pantalla*.kt` | Pantallas |

`app/prueba.keystore` firma solo las versiones de prueba. La llave de Google Play se crea aparte y **no** se guarda aquí.
