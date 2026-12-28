# Validación 1.3
- 31 pruebas JVM de configuración y 8 de copias/ZIP, sin modificar la persistencia ni los XML del catálogo.
- 9 pruebas de regresión Android simuladas: 11 variantes con nombres/paquetes de referencia, dos variantes con la misma etiqueta, inventario sin catálogo válido, actividad exportada, etiquetas del launcher distintas del nombre de aplicación, motores privados reconocidos pero no utilizables, índice externo consultado únicamente para paquetes instalados, exclusión de benchmark/juego genuino con paquete reutilizado por un emulador, paginación exacta Unicode/CRLF.
- 20 recorridos de menús Android simulados (incluidos detector de app instalada, selector buscable, edición paginada, aceptar y cancelar).
- Compilación local, versión 1.3 / código 4, mismo paquete y certificado que 1.1/1.2, firmas v2/v3 y alineación comprobadas.
- 235 referencias de paquete/actividad (204 paquetes externos distintos), 227 IDs incluyendo ES-DE. Fuentes consultadas y fijadas en FUENTES-DETECCION.md.
- 68 pruebas aprobadas en total. Las pruebas de detección usan paquetes/actividades simulados, no el inventario real del móvil. No se afirma que se detectaron los paquetes reales de Francisco ni que un juego arrancó. Se añadió el diagnóstico para comprobar los recuentos reales.
