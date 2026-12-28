# Validación 1.2
- 31 pruebas JVM de configuración, 8 pruebas de copias/ZIP, sin cambiar el código de persistencia ni los XML del catálogo.
- 3 pruebas de regresión Android simuladas: inventario con las 11 etiquetas de la captura (paquetes de prueba, no APKs reales instaladas); variantes con etiquetas iguales y paquetes distintos, desconocidos, búsqueda sin catálogo válido, actividad exportada y división exacta de XML con Unicode y CRLF.
- 20 recorridos de menús simulados: apertura, cancelación, edición paginada, cambios al avanzar/retroceder, validación completa, selector de sistema buscable, reglas, copias, fuentes y asistente.
- 62 pruebas aprobadas en total. Compilación local, versión 1.2 / código 3, paquete y certificado iguales a la edición genérica 1.1, firmas v2/v3 y alineación comprobadas.
- La lista del teléfono, el acceso a la carpeta ES-DE y un lanzamiento con ROM física requieren prueba real en Android. Ninguna simulación afirma que se detectaron los paquetes reales de la captura o que un juego arrancó.
