# Validación de RetroXML 1.0

- 16 pruebas JVM del catálogo XML: carga real, recuentos, conversión SAF, inserción, duplicados, fusión aditiva, validación y rechazo de DTD/XML roto.
- 8 pruebas JVM de copia ZIP, integridad, restauración de bytes, importaciones inválidas, edición de reglas y comandos.
- 12 recorridos Android simulados con Robolectric SDK 35: inicio, detector, edición, copias, asistente candidato sintético, volver, cancelar, confirmación de descarte, aceptación de borrador, rechazo de XML inválido y cancelación de descarga y de perfil SAF.
- APK compilada localmente, package y SDK comprobados con aapt, firma v2/v3 y alineación verificada.

No es prueba en dispositivo físico. El descubrimiento de emuladores reales, el lanzamiento de ROMs y los permisos del proveedor de documentos de cada dispositivo se deben comprobar en el móvil.
