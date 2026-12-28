# Validación 1.1
- 31 pruebas JVM de configuración: catálogo oficial, creación/edición/duplicación/eliminación de sistemas, reglas manuales, alta por actividad, sustitución de placeholder, edición de comandos, fusión, limpieza segura de bloques vacíos, detección de errores XML y perfiles SAF, y validación de fuentes.
- 8 pruebas JVM de ZIP, copias, edición y restauración.
- 16 recorridos Android simulados con Robolectric SDK 35: menús de inicio, detector, edición, copias, asistente de actividad, nuevo sistema, nueva regla, gestor de sistemas, fuentes y cancelación/confirmación.
- Dos descargas HTTPS reales verificadas con el código SourceSpec: repositorio público GitHub con commit fijado, y XML oficial de ES-DE. No se usó token privado.
- APK firmada localmente, package, firma y contenido comprobados; no contiene catálogo ni referencias personales.

Falta probar Android físico: detección de emuladores instalados, carga de ROM y permisos/escritura reales del proveedor de documentos.
