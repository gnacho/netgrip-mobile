# NetGrip Mobile

[Read in English](README.md)

App móvil nativa para [NetGrip](https://github.com/gnacho/netgrip), un panel de gestión de routers OpenWrt. Usa Kotlin Multiplatform y Compose Multiplatform. Android es el primer objetivo, con los targets de iOS preparados desde el inicio.

## Captura

<img src="docs/images/netgrip-mobile-dashboard.png" alt="Panel de NetGrip Mobile en Android con el medidor de salud, una gráfica de tráfico de 24 horas y la ficha del router" width="360">

*Datos simulados para la captura.*

## Estado

Este es el shell de solo lectura más las primeras acciones seguras sobre clientes. La pestaña de clientes permite renombrar un dispositivo, fijar su tipo, bloquearlo o desbloquearlo por banda, fijar o quitar su IP actual y enviar un paquete Wake on LAN. Toda escritura pide confirmación, muestra el error del servidor y vuelve a leer el estado del router. El resto de la app sigue en solo lectura.

La pestaña WiFi permite renombrar una red, cambiar su clave y seguridad, ocultarla o dejar de emitirla, ajustar canal, ancho y potencia de cada radio configurar las redes de invitados e IoT y poner un horario semanal por banda. Cada cambio se confirma, arma la ventana de reversión del router con cuenta atrás, no muestra la clave y relee el estado. Detalle en [docs/wifi-writes.md](docs/wifi-writes.md).

La pestaña Ajustes permite reiniciar el router, esperando a que vuelva a responder, cambiar la contraseña de administración, lo que cierra todas las sesiones del panel y devuelve al login, instalar el firmware del router cuando owut lo considera seguro actualizar el panel NetGrip y programar esa actualización a diario o cada semana dentro de una franja de dos horas. Detalle en [docs/system-actions.md](docs/system-actions.md).

Una pestaña de Copias guarda copias de la configuración del router, muestra qué cambiaría al restaurar una (comparada con una copia temporal del estado actual) y la restaura con confirmación destructiva. Detalle en [docs/config-snapshots.md](docs/config-snapshots.md).

Ajustes permite configurar avisos por Telegram y ntfy con sus botones de prueba, y la pestaña Diagnóstico ejecuta una comprobación del router y pruebas de ping, ruta, DNS y puerto, mostrando lo que midió el router. Detalle en [docs/notifications-diagnostics.md](docs/notifications-diagnostics.md).

Una pestaña de Acceso remoto muestra Tailscale, WireGuard, OpenVPN, DDNS y los permisos de entrada desde la WAN, recomienda Tailscale y avisa antes de publicar nada. Detalle en [docs/remote-access.md](docs/remote-access.md).

La app guarda tantas redes y routers como haga falta. La cabecera tiene un selector de red y otro de dispositivo, cada uno con su hoja, y cada router conserva su propia sesión cifrada. Los dispositivos se añaden por URL con las credenciales en el momento, o se importan del fleet del router. Detalle en [docs/multi-network.md](docs/multi-network.md).

Una pestaña de SQM muestra el reparto de ancho de banda del router y lanza su test de lag bajo carga, con las notas y los tiempos que midió el router, y aplica tasas con confirmación. Detalle en [docs/sqm.md](docs/sqm.md).

Un móvil puede emparejarse con un token por dispositivo en vez de con la contraseña del router: el router imprime un enlace `netgrip://pair`, la app guarda el token cifrado y un token `viewer` es de solo lectura en todo. Detalle en [docs/pairing.md](docs/pairing.md).

Ajustes responde ahora lo que antes solo vivía en las pantallas previas al shell: **Este dispositivo** enseña el router, la dirección y el permiso que resolvió el router, permite cambiar la dirección (se retira la entrada vieja con sus credenciales y el dispositivo sigue en su red) y olvidar el dispositivo. Cada **red** lleva una nota libre de cómo se llega a ella (LAN, FRP, Tailscale), así conviven varias redes con rutas distintas. Y conectar con un router trae la **flota** de su panel a esa misma red, solo con nombres y direcciones. Ajustes también configura avisos por email con SMTP, contraseña de escritura única y botón de prueba. La pestaña de Flota reinicia toda la flota en una acción y enseña qué respondió cada router. Detalle en [docs/settings.md](docs/settings.md).

Ajustes escribe además las preferencias del propio router: la zona horaria y el servidor NTP (elegidos del catálogo que trae el equipo y enviando solo lo que cambia), mDNS, IPv6 y, desde Diagnóstico, apagar todas las luces. IPv6 es la única arriesgada y el router la deshace solo, así que la app cuenta el veredicto en vez de dar el cambio por bueno. Detalle en [docs/preference-writes.md](docs/preference-writes.md).

Ajustes muestra además los dos avisos de seguridad que calcula el panel: los CVE conocidos del kernel en marcha, distinguiendo los que arregla de verdad una actualización de firmware de aquellos cuya rama ya no recibe arreglos, y si la serie de OpenWrt sigue mantenida aguas arriba. Un kernel limpio y una serie viva no son noticia, así que la tarjeta solo aparece cuando hay algo que contar, y un panel antiguo que responde 404 no cambia nada. Detalle en [docs/advisories.md](docs/advisories.md).

Ajustes enseña además el **historial de cambios** del panel: los últimos cambios arriesgados, qué tocó cada uno y un botón que devuelve la configuración que había antes. Deshacer no es una restauración silenciosa, pasa por la misma ventana de confirmación que el cambio que deshace, así que la app abre esa ventana en vez de dar el deshacer por cerrado. El router arma una ventana cada vez, y la app también guarda una sola, compartida por WiFi y Ajustes. Detalle en [docs/change-journal.md](docs/change-journal.md).

Diagnóstico lee además la temperatura del router: las zonas térmicas del kernel y los chips hwmon, de la más caliente a la más fría, con el ciclo del ventilador cuando algún driver lo publica. Caliente es lo que el propio sensor llama crítico, así que una lectura sin umbral declarado no recibe opinión, y un router sin sondas no dibuja la tarjeta. La curva del ventilador se queda en el panel. Detalle en [docs/thermal.md](docs/thermal.md).

Una pestaña de Tráfico muestra quién movió más bytes y con qué protocolos y aplicaciones, tomado de la contabilidad del router (`nlbwmon`) y de su DPI (`netifyd`). Los contadores se muestran como los midió el router, nunca convertidos en tasas. Cada dispositivo puede llevar además una cuota de datos, un límite de velocidad y un horario de bloqueo, con cada cambio confirmado y releído. Detalle en [docs/traffic.md](docs/traffic.md).

Una pestaña de Flota lista los routers que el panel gestiona juntos, comprueba uno o todos (versión y alcance), muestra los peers que se anuncian en la LAN y los adopta con su contraseña, que el panel verifica antes de guardar nada, y añade el router adoptado a la red elegida en el diálogo. También actualiza en lote los que tienen versión nueva, de uno en uno, con el resultado por dispositivo: actualizado, sin confirmar, error u omitido con su motivo, y se puede detener en la siguiente comprobación. La misma pestaña compara el WiFi de toda la flota, porque el roaming necesita el mismo SSID, el mismo cifrado y la misma contraseña en todos los nodos: un SSID distinto tapa cualquier otra diferencia, y una comparación a la que le falta un nodo se cuenta como incompleta, no como coincidencia. Detalle en [docs/fleet.md](docs/fleet.md).

Una pestaña de Almacenamiento lista los discos que ve el router y los monta o desmonta: el diálogo de montaje pide el punto de montaje y un interruptor de solo lectura, y solo se desmontan los montajes creados desde el panel, así que uno hecho a mano se muestra sin botón. Enseña también qué llena la flash del propio router, el registro de consultas, las copias de la configuración y los logs que mide el panel, y libera los que el router marca como limpiables, releyendo después en vez de restar el número que esperaba liberar. Detalle en [docs/storage.md](docs/storage.md).

En cada pull request el CI pasa los tests de host de Android, el APK de depuración y la compilación de release con R8. Las pruebas en emulador están hechas contra una API simulada, y las pestañas de tráfico, flota y almacenamiento se han comprobado contra un AX9000 real a través de un puente local que respondía al login con una sesión del panel: todo lo que muestran venía del router.

El shell está descrito en [docs/readonly-shell.md](docs/readonly-shell.md), las escrituras en [docs/client-writes.md](docs/client-writes.md), las de WiFi en [docs/wifi-writes.md](docs/wifi-writes.md), las lecturas de tráfico en [docs/traffic.md](docs/traffic.md), las de sistema en [docs/system-actions.md](docs/system-actions.md), el acceso remoto en [docs/remote-access.md](docs/remote-access.md) y las redes y dispositivos en [docs/multi-network.md](docs/multi-network.md).

## Navegación

La app sigue el modelo de datos: la pantalla de inicio es el listado de redes, al tocar una se ven sus dispositivos y al abrir un dispositivo aparece su configuración. El botón atrás del sistema recorre el mismo camino al revés. La cabecera del dispositivo mantiene las pastillas de red y dispositivo como atajo.

<p float="left">
  <img src="docs/images/netgrip-mobile-networks.png" alt="Listado de redes con la actual marcada" width="240">
  <img src="docs/images/netgrip-mobile-devices.png" alt="Listado de dispositivos de una red con rol y estado de conexión" width="240">
</p>

## Interfaz

La app reproduce el sistema visual del panel web de NetGrip en vez de inventar otro: la misma paleta clara y oscura, espaciados, radios, bordes de tarjeta, pills y escala tipográfica, tomados de `app/src/index.css` del panel. La navegación es un menú lateral agrupado: fijo en pantallas anchas, rail en tablet y desplegable en el móvil. Los tres modos de tema se guardan en el dispositivo. La interfaz habla los mismos quince idiomas que el panel del router: inglés, alemán, castellano, francés, indonesio, italiano, portugués (de Portugal), turco, vietnamita, ruso, chino, japonés, coreano, hindi y bengalí. Una instalación nueva arranca en el idioma del móvil si la app lo habla, y en inglés si no; el idioma se cambia en Ajustes o en la pantalla de bienvenida, se guarda en el dispositivo y se aplica sin reiniciar la app. Antes de añadir una cadena, mira [CONTRIBUTING.md](CONTRIBUTING.md#translations).

Los iconos son los mismos vectores Lucide que usa el panel web, generados como `ImageVector` de Compose a partir de los SVG originales. No se empaqueta ningún pack de iconos, así que el resultado coincide sin sumar decenas de megas.

El Panel dibuja una gráfica real de tráfico con `GET /api/history`, que el router muestrea cada cinco minutos y guarda 24 horas. La gráfica muestra tasas derivadas de los contadores acumulados, con ventana de 1, 6 o 24 horas y guía al tocar. El detalle del cliente muestra el tráfico de la conexión actual como barra repartida, porque la API no guarda serie por cliente.

## Requisitos

- JDK 17
- Android Studio con soporte para AGP 9.5
- Android SDK con platform 37
- Gradle 9.7.0 mediante el wrapper

Si `gradlew` no tiene permiso de ejecución, ejecuta `chmod +x gradlew`.

## Estructura

```text
shared/       API, sesión, storage cifrado, viewmodels y UI Compose compartidos
androidApp/   punto de entrada Android, MainActivity y manifiesto
iosApp/       placeholder documentado, requiere Mac
docs/         ADRs y especificación de la fase 1
```

El módulo `shared` usa el plugin `com.android.kotlin.multiplatform.library` de AGP 9. La app Android usa el Kotlin integrado de AGP, por lo que no aplica el plugin `org.jetbrains.kotlin.android`.

## Comandos principales

```sh
./gradlew :shared:testAndroidHostTest
./gradlew :androidApp:assembleDebug
```

El primer comando ejecuta los tests de `commonTest` con Ktor MockEngine. El segundo genera el APK de depuración.

## Seguridad

- Se guarda el token de sesión cifrado en vez de la contraseña por defecto. Android usa Android Keystore e iOS usará Keychain.
- Un 401 marca la sesión como caducada y vuelve al login. Un 429 respeta `Retry-After`.
- La app no acepta todos los certificados TLS. Un certificado autofirmado solo se acepta tras confirmar su huella, que queda fijada para ese router: si más tarde aparece otro certificado, la conexión se bloquea en vez de aceptarlo sin avisar, y la app enseña la huella vieja y la nueva para que confíes en la nueva de forma explícita.

Los detalles están en [ADR 0002](docs/adr/0002-sesiones-y-secretos.md) y [ADR 0003](docs/adr/0003-tls-huella-por-router.md).

## Licencia

AGPL-3.0. Ver [LICENSE](LICENSE). Si en el futuro se reutiliza código de luci-mobile, se mantendrán sus avisos GPL-3.0. Ver [ADR 0001](docs/adr/0001-app-nativa-kmp.md).
