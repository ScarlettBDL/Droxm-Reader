# Droxm Reader

Lector de PDF para Android con biblioteca tipo estantería.

## Uso
1. Elegí una carpeta y copiá tus PDFs ahí.
2. Cada subcarpeta aparece como un estante, y las carpetas dentro de un estante son grupos.
   Los grupos de "Sueltos" se guardan en la carpeta `Sueltos` (nombre reservado). No se leen niveles más profundos.
3. Mantené apretado un libro para cambiarle el nombre, moverlo o crear un grupo.
   Al tocar un grupo se despliega: `+` agrega varios PDFs y `⋮` cambia nombre y color o lo desarma.
   Los cambios se hacen sobre los archivos reales (el color se guarda solo en la app).

Al leer: tocá a la izquierda o derecha para pasar de página, o usá los botones de volumen
(bajar = siguiente). Tocá el centro para ver los controles. Pellizcá para hacer zoom.

El progreso se guarda por nombre y estante: si renombrás o movés un PDF desde fuera de la app,
ese libro empieza de nuevo. Cambiar de carpeta principal borra el progreso guardado.

## Compilar
Cada push a `main` genera el APK en GitHub Actions (artefacto `Droxm-Reader-APK`).

## Firma
`keystore/droxm-reader-provisoria.jks` (alias `droxm`, clave `droxmreader`) es **provisoria** y,
al estar en un repo público, cualquiera puede firmar con ella. Antes de distribuir la app,
generá una nueva y guardala en GitHub Secrets. Al cambiarla hay que desinstalar la versión anterior.
