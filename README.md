# RetroXML · ES-DE (gestor independiente)
Aplicación Android privada para gestionar las configuraciones de ES-DE de Francisco.
Estética retro, logo ES-DE de referencia y ningún cambio automático en ES-DE.

## APK de pruebas
- [RetroXML 1.0](apk/RetroXML-1.0.apk), Android 8 o posterior (minSdk 26).
- Paquete independiente `com.retroxml.manager`; firma de pruebas exclusiva del proyecto.
- Selecciona la carpeta **ES-DE/custom_systems** con sus dos XML usando el selector Android.
- Si no tienes los archivos, exporta el ZIP del borrador y copia sus XML a esa carpeta antes de vincularla.
- Descarga las configuraciones públicas desde fran: `ranalcolea/custom_system-ES-DE-Android` (master); perfiles normal y SAF separados. La descarga nunca escribe directamente en ES-DE.
- Detector: PackageManager, actividades exportadas/accesibles, resolución de VIEW con URI, reglas del catálogo y búsqueda de algunas claves literales en los DEX (máximo 24 MiB). No se ejecuta código de los emuladores para analizarlo. No usa IA remota. Los resultados son candidatos: las claves no demuestran que un Intent concreto sea compatible.
- Prueba local: selecciona una ROM que ya tengas, elige actividad y comando. Verificación manual si el juego arranca. Los comandos complejos o rutas físicas deben comprobarse en ES-DE. La app no adquiere juegos ni BIOS.
- Edición: añade regla y comando a un sistema, edita componentes en orden, comandos por consola o XML completo. Valida antes de aceptar. La fusión GitHub conserva comandos/etiquetas conflictivos y agrega alternativas que no existan.
- Copias: antes de guardar se verifica que los archivos no hayan cambiado, se guarda un ZIP interno, se registra la operación y se comprueba la lectura posterior. Hay recuperación manual si la escritura SAF se interrumpe. Exporta las copias fuera de la app para que no se pierdan al desinstalar. No modifica ROMs.
- Perfil SAF: adapta el parámetro ROM de RetroArch; no convierte los demás emuladores. Concede acceso a las carpetas desde RetroArch cuando sea necesario. Al guardar se utiliza `es_systems.xml`, no un tercer fichero.
- Consulta a GitHub solo al pulsar Descargar. No se envían paquetes instalados, ROMs ni configuraciones. Permiso de visibilidad de paquetes para mostrar emuladores, sin analíticas.

## Compilación
Proyecto Gradle Android estándar (AGP 9.1.1, Gradle 9.3.1, compileSdk 37) y ruta reproducible sin CI:
`COMPILAR.sh` usando JDK 17+ y Android SDK Build Tools 36.0.0. En la compilación local se usó plataforma 37.0, target 35. Configura ANDROID_HOME, JAVA_HOME, ANDROID_JAR si procede, y una clave local mediante RETRO_KEYSTORE, RETRO_ALIAS, RETRO_STOREPASS y RETRO_KEYPASS. No se publica ninguna clave.
`tests/ConfigTest.java` y `tests/StorageTest.java` se ejecutan como pruebas JVM; la segunda usa android.jar en el classpath para vincular la clase Storage. No hay prueba real de proveedores SAF, emuladores o ROMs en Android físico.

## Créditos
ES-DE Frontend: https://es-de.org/ y https://gitlab.com/es-de/emulationstation-de. Logo de referencia `resources/graphics/window_icon_256.png` del proyecto ES-DE; RetroXML es independiente y no es una aplicación oficial de ES-DE. Configuración inicial personalizada facilitada por Francisco (Retrofrikis), conservada con sus comentarios. Licencia del logo y proyecto de referencia incluida en NOTICE-ES-DE.txt.

**Estado 1.0:** 24 pruebas JVM + 12 recorridos simulados Android superados. Ver [PRUEBAS.md](PRUEBAS.md).
