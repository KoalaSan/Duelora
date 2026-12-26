# Duelora progress

Last updated: v0.3.0

Repository: https://github.com/KoalaSan/Duelora

## Delivered
- [x] Native Android room host bound to one private local IPv4 interface.
- [x] Self-contained Safari/Chrome guest client served by the host.
- [x] HTTP + WebSocket transport with a random per-room key.
- [x] Server-authoritative Tic-tac-toe, rock-paper-scissors, and simultaneous character-card duel with host-selected pack/rounds.
- [x] Offline host catalog, pack manifest/hash generation, local pack manager, SQLite player collections, and paginated browser collection protocol.
- [x] Imported and deduplicated 10,352 Wikidata fictional-character QIDs into an offline, text-only playable pack.
- [x] Added 493 verified ARK creature cards (178 verified wiki pages); excluded seven cards for three unverified pages and included no ARK images.
- [x] Added local player inventory, starter cards, daily/match rewards, coins, packs, duplicate materials/crafting, deck editing, custom-deck battles, and profile backup/import.
- [x] Wikidata CC0 metadata importer; no character images fetched.
- [x] Original app icon, privacy/network guidance, architecture/protocol/research notes.
- [x] Public independent GitHub repository, source ZIP, GitHub Actions APK build, and APK artifact.

## Not yet implemented
- [ ] QR generation/scanning and NSD/mDNS room discovery.
- [ ] Native app join client; Android guests currently join in a browser.
- [ ] Trading, missions, tournaments, leaderboards, and most of the other requested games.
- [ ] Extended collection features such as badges, achievements, complete franchise-specific assets, and cross-device sync service.
- [ ] Persistent translations, themes, accessibility settings, and media catalogue.
- [ ] AAB packaging and a GitHub Release. Release publishing is wired to tags but requires a stable signing keystore configured as repository Actions secrets.
- [ ] Automated Android-to-Android, Android-to-iPhone, hotspot, latency, lifecycle, battery, and security integration tests.

## Verification
- Node guest-client tests: 4 passed; Python importer/package/catalog tests: 16 passed, including the combined 10,845-card catalog and ARK license/image checks.
- Android manifest/icon XML, catalog JSON, pack SHA-256 hashes, offline asset checks, and Git whitespace checks: passed.
- GitHub Actions run [51324780224](https://github.com/KoalaSan/Duelora/actions/runs/51324780224): successful; APK compiled, signed, verified by `apksigner`, and ZIP packaged.
- No v0.3.0 APK is available yet: local Java tools fail at JVM startup because executable memory pages cannot be marked in this environment. CI has not yet built this expansion.
- No physical-device or cross-network play tests have been run.
- The supplied 300-card assets remain license-unverified and archived locally outside the installable catalog and APK assets. The 10,352 count is based on automated Wikidata class matches; those classifications have not been manually audited, and no licensed character images are included.

## 0.3.1 · Isla de Duelora
Mapa nativo con selección de los cuatro modos, sala y acceso a la colección. Invitados con fondo local protegido por la clave de sala. 4 pruebas Node superadas. La JVM del teléfono falla al iniciar, compilación delegada a Actions. Pendiente comprobar en dispositivos.

## 0.4.0 · Multiverse
El modo inicial es Duelo de mazos. Accesos Cartas, Mazos, Batalla y Sala. Los minijuegos están en Más. El anfitrión usa el mismo cliente de navegador que los invitados, con un secreto de sala independiente para iniciar rondas. Solo se comparte el enlace sin fragmento. Usar redes de confianza, el HTTP local no cifra el tráfico.
El cliente tiene 6 pruebas Node, incluida la creación y selección del mazo inicial. Pendiente probar dos teléfonos y Safari. Ilustración de portada original, el catálogo actual usa fichas sin retrato.
El APK multiverse de CI tiene un identificador de instalación separado para convivir con una firma anterior. No comparte la base de datos. Exportar el perfil antes de cambiar de instalación e importarlo en Sobres. Las compilaciones de rama no tienen clave de firma estable.

## 0.5.0 · Duelora Play
Nueva instalación com.buddyapps.duelora.play para permitir actualizaciones con una firma de publicación estable. Las dos compilaciones anteriores se firmaron con claves temporales. Para conservar cartas y mazos, exportar el perfil antiguo e importarlo desde Sobres.
El cliente compartido se ejecuta en una WebView dentro de Android. Individual enlaza solo a 127.0.0.1 y juega contra Nova. Activar modo servidor cambia a una sala Wi-Fi, reinicia la partida y conserva el perfil del anfitrión. Desactivar cierra la sala. Se puede entrar mediante enlace de IP privada desde Servidor o desde Safari y Chrome. Usar solo redes y anfitriones de confianza.
Siete pruebas automatizadas del cliente. Pendiente comprobar entrenamientos, importación de perfiles y partidas en dispositivos físicos.

## 0.6.0 · Galería y Tres coronas
La galería incluye todas las cartas instaladas. Mis cartas y el editor muestran las propias. Hay búsqueda, filtros, salto de página y fichas ampliadas. Los nuevos iconos vectoriales y emblemas son originales. Los emblemas no representan retratos oficiales.
Mazos, cartas al azar y Tres coronas se eligen en Inicio. En Tres coronas vence quien gane tres rondas, con empates sin corona. El anfitrión mantiene el tanteo. Las invitaciones incluyen la dirección privada y la clave de sala. Usar Compartir invitación en el anfitrión y Pegar invitación en el otro Android, o abrir el enlace en Safari. No se requiere Internet para jugar.
Nueve pruebas de cliente superadas en Node. Aún falta probar Android contra Android y Safari en Wi-Fi doméstico y punto de acceso reales.

## 0.7.0 · Manos y temporadas
En Mazos y Tres coronas el anfitrión mantiene cinco cartas por jugador. El mensaje privado private_hand entrega las cartas propias al repartir y reconectar. throw indica slot, match y round. Se conserva el resto de la mano y en Mazos se barajan los descartes cuando se agota el montón. El modo Al azar conserva una única carta. Lanzamiento por toque o deslizamiento, con reducción de movimiento.
Temporadas activas T1 ARK (493), T2 Duelora Original (300, autorización del titular para el APK y el repositorio) y T3 Multiverso (10.352). Las referencias a GTA V y VI son únicamente planes, sin contenido ni sobres activos. Cada temporada tiene su propio filtro y sobres.
11 pruebas Node y 16 Python superadas en local. Pendiente comprobar dos dispositivos físicos y la fluidez de las animaciones en Safari.

## 0.8.0 · Cartas ilustradas
11.181 cartas, nueve temporadas. T4–T9 son mundos originales de Duelora. Incluyen 36 personajes nuevos. No hay personajes nuevos de las franquicias solicitadas. Hay 450 fichas con retrato contando variantes (300 Duelora Original, 114 ARK y 36 nuevas). Las demás combinan un paisaje simbólico y un emblema. Las imágenes se sirven por celda y se reutilizan en la galería, la mano y el combate. Los SVG antiguos se conservan para compatibilidad. Verificación pendiente en teléfonos físicos.

## 0.9.0 · Fauna y ciudades
Las 493 cartas de ARK corresponden a 177 nombres con arte propio por nombre. Los retratos y las interpretaciones de fauna o mitología cubren 403 cartas. Otras 90 muestran arte simbólico específico (36 motivos). No son imágenes oficiales ni reconstrucciones científicas. Asfalto Eléctrico y Costa Ámbar suman 36 personajes originales nuevos, independientes de GTA. Los 11.181 registros anteriores se han conservado sin cambios. Total 11.217. Superadas 16 pruebas Python y 12 del cliente. Pendiente verificar la actualización en dispositivos reales.

## 0.10.0 · Guardianes del Prisma
Se integran las novedades de 0.9.0. Las 36 ilustraciones originales de T10 tienen sus propias cartas y también se combinan con efectos, emblemas y colores para 10.352 ediciones simbólicas de Multiverso. El mapa de ediciones es persistente por ID. No son retratos de los personajes nombrados. Filtros de rareza y favoritas, progreso individual por temporada, navegación entre fichas de la página y un guardián incluido en la recompensa diaria. Pendiente probar la actualización en dispositivos reales.

## 0.11.0 · Mesa de combate
Mano en dos filas en móviles verticales y una en horizontal con espacio suficiente. Se puede ampliar la mano, seleccionar desde la ficha sin enviar la jugada y consultar las cartas reveladas. El gesto de lanzamiento se conserva. Pasaron 13 pruebas del cliente y 16 de importación. Se midió en Chromium con una mano de prueba en 320×535, 360×640, 412×820 y 740×360. Pendiente comprobar WebView y Safari en dispositivos físicos.

## 0.12.0 · Flujo de partida
Registro visual de las últimas jugadas, vibración táctil al elegir y lanzar cartas y resumen de victoria o empate. Escape cierra la ficha ampliada y la mesa conserva las áreas táctiles de selección. La mano de combate pasa a ser un abanico estilo póker con cinco cartas más grandes, arte plano sin degradados, texto visible de A/D en cada carta y espaldas del rival más grandes que siguen ocultas hasta que ambos jueguen. Se puede elegir carta individualmente y lanzarla con toque o deslizamiento; en Mazos se lanza la carta seleccionada del mazo y el modo Al azar conserva una única carta.

## 0.12.1 · Reconexión
Recuperación tras restaurar la página o perder la respuesta del servidor, descarte de conexiones antiguas y bloqueo de lanzamientos sin conexión. 15 pruebas web y 16 Python correctas. Pendiente prueba física.
