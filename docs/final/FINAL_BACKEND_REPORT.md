# Informe final backend local

Monolito Spring Boot conservado. Se añadió login OAuth2 condicional Google/GitHub con ticket opaco de 60 s, un uso y almacenamiento por hash; vínculo de proveedor separado de cuenta local. `/api/v1/auth/me` informa `hasLocalPassword` solo en perfil privado. Red team motivó cabecera `Referrer-Policy: no-referrer` en redirecciones con ticket y timeout de consulta GitHub. Se corrigieron autoría de reseña, asociación de rutas anidadas de borrado, validación de medios y exposición de errores.

`./mvnw verify` final: 80 tests, 0 fallos, 0 errores. Servidor perfil `dev` con H2 inició y `/actuator/health` respondió `UP`; estos datos son de desarrollo. PostgreSQL/Flyway V4 en base limpia y OAuth real requieren entorno externo y credenciales.

`openapi-local.json` captura 63 paths y 34 esquemas del perfil `dev` con OAuth desactivado; por eso no lista la ruta condicional de inicio OAuth. `collectioneer-local.postman_collection.json` incluye diez solicitudes de referencia, incluidos start/exchange OAuth. Importación Postman no sustituye validación de proveedor en navegador.
