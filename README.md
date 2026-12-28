# RetroXML · ES-DE (edición genérica 1.4)

Gestor independiente para configuraciones Android de ES-DE. Interfaz retro, sin personalizaciones ni cuentas preconfiguradas.
[APK compilada](apk/RetroXML-Generico-1.4.apk). Android 8 o posterior. Paquete `com.retroxml.manager.generic`, firma de pruebas propia de la edición genérica.

## Cómo usarlo
1. Elige la carpeta `ES-DE/custom_systems` desde el selector Android. Si no existen los XML, puedes inicializarlos con el borrador tras confirmar.
2. **Fuentes y repositorios:** guarda tus propios repositorios GitHub (propietario/repositorio, rama o commit, carpeta), dos URL HTTPS públicas o carga un ZIP. Para GitHub privado puedes utilizar un token de lectura temporal, enviado exclusivamente a api.github.com y nunca guardado. Se fija un commit para leer ambos XML de GitHub.
3. **Emuladores:** lista automáticamente las aplicaciones instaladas visibles para Android, agrupando candidatos por catálogo oficial/personal, nombre y actividades. Busca también las aplicaciones desconocidas; no se ocultan por falta de coincidencia con el catálogo. Consulta inventario de aplicaciones/paquetes, nombres del icono y LauncherApps del perfil actual. Busca directamente 227 IDs documentados por ES-DE, Daijishō y Papaya, además de referencias comunitarias. El [índice de referencias](FUENTES-DETECCION.md) no altera los XML ni crea emuladores ficticios. El diagnóstico local muestra recuentos por API y estado del permiso de inventario. Examina actividades exportadas, filtros VIEW y posibles claves en DEX. Selecciona una ROM local de prueba y confirma si arrancó el juego. La prueba final debe hacerse desde ES-DE.
4. **Editar:** organiza sistemas, reglas, XML y herramientas. Los dos XML se dividen en páginas editables (anterior, siguiente e ir a página), que conservan las ediciones al navegar; Aceptar valida el archivo completo. El selector de destino permite buscar por nombre. La edición de metadatos valida solo los campos modificados y conserva los formatos legados, las rutas y los comandos. Si ambos XML están dañados, puedes corregir uno cada vez en un borrador local; la aplicación a ES-DE exige los dos válidos. Crea sistemas desde plantilla o manualmente, duplica sistemas completos, edita nombre/ruta/extensiones/plataforma/tema, añade o elimina comandos, crea y edita reglas y componentes, valida o edita ambos XML completos. Un sistema creado sin emulador puede pasar directamente al detector. No mueve ni borra ROMs. La limpieza elimina solo los bloques system realmente vacíos; conserva comentarios.
5. **Copias:** ZIP antes de guardar y comprobación posterior. Cambios de archivos externos se detectan. Existe recuperación de escrituras interrumpidas; toca una copia para restaurarla o guardar su ZIP fuera de la app. SAF y modo normal son perfiles RetroArch alternativos; conserva una copia del perfil anterior.

El catálogo de partida es un snapshot de los XML oficiales de ES-DE (106 reglas, 195 sistemas, 748 comandos). Se puede reemplazar como borrador o fusionar, preservando los conflictos. No necesita root ni ADB. Solo se consulta Internet al solicitar descargar archivos. No usa IA en nube ni transfiere inventario de apps o ROMs. Inspección local de DEX limitada a 24 MiB. No garantiza compatibilidad de actividad, claves ni cores sin prueba del usuario.

## Compilación
Proyecto Gradle Android estándar (AGP 9.1.1 / Gradle 9.3.1 / compileSdk 37) y script `COMPILAR.sh` con SDK y JDK 17+. Usa tu clave local mediante RETRO_KEYSTORE, RETRO_ALIAS, RETRO_STOREPASS y RETRO_KEYPASS. Las claves nunca forman parte de Git. Target API 35, min 26.

## Créditos
ES-DE Frontend: https://es-de.org/ y https://gitlab.com/es-de/emulationstation-de. Logo `resources/graphics/window_icon_256.png` y catálogo inicial `resources/systems/android/es_find_rules.xml` y `es_systems.xml` de ES-DE, licencia en NOTICE-ES-DE.txt. RetroXML no es una aplicación oficial de ES-DE.

Validación: 56 pruebas JVM y 32 pruebas Android simuladas (88 aprobadas). Dos descargas reales verificadas en la versión anterior; falta repetir el uso en un teléfono físico. [Detalles](PRUEBAS.md).
