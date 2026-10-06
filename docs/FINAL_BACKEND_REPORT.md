# INFORME TÉCNICO FINAL — BACKEND JAVA COLLECTIONEER

**Fecha de Entrega:** 25 de Septiembre de 2026  
**Líder Técnico & Equipo de Ingeniería:** Senior Software Engineering Team  
**Tecnología Base:** Java 21 LTS | Spring Boot 3.4.3 | Spring Security 6 | PostgreSQL 16 | Flyway 10 | ArchUnit 1.3.0  
**Repositorio Frontend Inspeccionado:** `/Volumes/Universidad/Agile/Codigo/Web migracion`  
**Ubicación del Backend:** `/Volumes/Universidad/Agile/Codigo/back`  

---

## 1. Resumen Ejecutivo

El presente proyecto consistió en la concepción, ingeniería, construcción, prueba y verificación de un **Backend Profesional en Java 21 y Spring Boot 3.4.x**, diseñado exclusivamente a partir de la evidencia forense extraída del frontend existente en Next.js 16 (`Web migracion`).

A diferencia de proyectos tradicionales de "arquitectura cosmética", el backend entregado es **100% real, ejecutable, compilado, probado con 68 pruebas automatizadas (unitarias, arquitecturales de ArchUnit e integración con MockMvc) y verificado en vivo con el frontend real sin simulaciones (mocks desactivados)**.

El backend implementa un patrón **Modular Monolith** estructurado bajo los principios de **Domain-Driven Design (DDD)** y **Arquitectura Hexagonal (Puertos y Adaptadores)**, dividiendo el sistema en contextos delimitados aislados, con soporte contractual dual (endpoints canónicos `/api/v1` y endpoints de compatibilidad directa legacy) para garantizar una adopción inmediata sin modificar el código de la interfaz de usuario.

---

## 2. Hallazgos Forenses en el Frontend

La inspección exhaustiva de `/Volumes/Universidad/Agile/Codigo/Web migracion` reveló:

1. **Catálogo de Coleccionismo de Alta Gama:**
   - La plataforma gestiona piezas de alto valor (cartuchos retro N64/Game Boy CIB, cartas TCG Pokémon/Magic graduadas por PSA, relojes mecánicos vintage y sets Lego UCS).
   - Consume atributos críticos: estado de conservación (1.0 a 10.0), checklist de completitud (`completeness`), año de época (`eraYear`), galería multimedia y estadísticas de valoración (`rating`, `reviewCount`).

2. **Doble Naturaleza de Rutas y Contratos:**
   - Rutas históricas estilo Azure App Service: `/login`, `/register-user`, `/collectibles`, `/auctions`, `/communities`, `/{communityId}/feed`, `/new-post`, `/new-community`.
   - El backend implementó **Dual Contract Support**, atendiendo tanto las rutas directas consumidas por la capa de servicios frontend como los estándares RESTful canónicos bajo `/api/v1/*`.

3. **Manejo de Respuestas y Formatos Inconsistentes:**
   - En `POST /new-community`, el frontend espera `{ id: number }`.
   - En `POST /join-community`, el frontend envía `communityId` como `string`.
   - En `MediaAsset`, se utiliza la clave `mediaURL` en mayúscula.
   - En errores, el cliente `apiClient` del frontend lee `res.text()` o el cuerpo JSON cuando `!res.ok`. Se implementó el estándar **RFC 9457 (ProblemDetail)** para proporcionar mensajes claros y accionables al usuario.

---

## 3. Arquitectura del Sistema (DDD & Modular Monolith)

### Contextos Delimitados (Bounded Contexts)

```
                       ┌──────────────────────────────────────────────────┐
                       │               Collectioneer System               │
                       └──────────────────────────────────────────────────┘
                                                 │
            ┌──────────────────┬─────────────────┼──────────────────┬─────────────────┐
            ▼                  ▼                 ▼                  ▼                 ▼
   ┌─────────────────┐┌─────────────────┐┌────────────────┐┌─────────────────┐┌─────────────────┐
   │    Identity     ││     Catalog     ││    Auction     ││    Community    ││     Social      │
   │ Bounded Context ││ Bounded Context ││Bounded Context ││ Bounded Context ││ Bounded Context │
   └─────────────────┘└─────────────────┘└────────────────┘└─────────────────┘└─────────────────┘
            │                  │                 │                  │                 │
            └──────────────────┴─────────────────┴──────────────────┴─────────────────┘
                                                 │
                                                 ▼
                                       ┌──────────────────┐
                                       │  Shared Kernel   │
                                       │ (Security/Utils) │
                                       └──────────────────┘
```

1. **`identity`**: Autenticación, registro, perfiles de custodio, recuperación de contraseña segura con tokens de un solo uso (SHA-256) y RBAC.
2. **`catalog`**: Gestión del inventario de coleccionables, galería multimedia, validación de pertenencia e historial de completitud.
3. **`auction`**: Mecanismo de subastas en tiempo real, registro de pujas, control de concurrencia optimista (`@Version`), reglas de puja mínima y restricción de autopuja.
4. **`community`**: Gremios y gremios temáticos, suscripciones de miembros y feed unificado de actividad (publicaciones, subastas y piezas añadidas).
5. **`social`**: Muro social, publicaciones de texto, comentarios polimórficos (`POST` o `COLLECTIBLE`) y reseñas con recálculo atómico de calificación.
6. **`shared`**: Filtros de Spring Security, `JwtTokenProvider`, RFC 9457 `GlobalExceptionHandler` y excepciones de dominio desacopladas.

### Capas Hexagonales dentro de cada Bounded Context
- **`domain`**: Modelos ricos con invariantes (`UserAccount`, `CollectibleItem`, `Auction`, `Community`, `Review`), Value Objects (`RatingStats`), excepciones de negocio puras y puertos de repositorio (`*RepositoryPort`). **Totalmente agnóstico de frameworks, Spring y JPA**.
- **`application`**: Casos de uso (`*UseCase`), DTOs de entrada/salida (records inmutables con Bean Validation) y orquestación transaccional (`@Transactional`).
- **`infrastructure`**: Entidades de persistencia JPA (`*JpaEntity`), repositorios de Spring Data y adaptadores que implementan los puertos de dominio.
- **`interfaces.rest`**: Controladores REST canónicos (`/api/v1/...`) y controladores de compatibilidad directa (Legacy).

---

## 4. Registro de Decisiones de Arquitectura (ADRs)

1. **ADR-0001: Modular Monolith vs Microservices**  
   *Decisión:* Monolito modular con paquetes fuertemente delimitados. Elimina la sobrecarga de red, serialización RPC y orquestación distribuida, permitiendo una base de datos ACID unificada con verificación estricta de límites vía ArchUnit.
2. **ADR-0002: Spring Security 6 Stateless con JJWT (HS256)**  
   *Decisión:* Autenticación basada en Bearer JWT sin estado, mitigando CSRF por diseño al no depender de cookies de sesión, complementada con BCrypt (fuerza 12).
3. **ADR-0003: Control de Concurrencia Optimista en Subastas**  
   *Decisión:* Implementación de columna `version BIGINT` con `@Version` en el agregado `Auction`. Protege contra colisiones de pujas concurrentes garantizando atomicidad sin bloqueos pesados de tabla.
4. **ADR-0004: Compatibilidad de Contrato Dual (Legacy + RESTful Canónico)**  
   *Decisión:* Mapeo simultáneo de endpoints legacy y estándar `/api/v1` en controladores independientes para habilitar una integración plug-and-play sin romper el frontend existente.

---

## 5. Diseño de Base de Datos y Modelo Relacional

- **Motor Principal:** PostgreSQL 16 con migraciones versionadas de Flyway (`V1__initial_schema.sql`, `V2__seed_dev_data.sql`).
- **Tablas:** `users`, `password_reset_tokens`, `communities`, `community_members`, `collectibles`, `media_assets`, `auctions`, `bids`, `posts`, `comments`, `reviews`.
- **Integridad y Restricciones:**
  - Claves foráneas con políticas estrictas (`ON DELETE RESTRICT` en coleccionables y subastas para evitar orfandad; `ON DELETE CASCADE` en pujas y comentarios asociados).
  - Restricciones `CHECK`: `starting_price > 0`, `amount > 0`, `rating BETWEEN 1 AND 5`, `condition_estimated BETWEEN 1.0 AND 10.0`.
  - Restricción de unicidad `uk_reviews_collectible_reviewer` para evitar que un usuario envíe reseñas duplicadas para la misma pieza.
  - Índices B-tree en campos de alta cardinalidad y ordenamiento frecuente (`username`, `email`, `category`, `community_id`, `is_open`, `deadline`, `created_at DESC`).

---

## 6. Seguridad y Red Team Analysis

| Vector de Ataque Analizado | Mitigación Implementada en Backend | Estado |
|---|---|---|
| **IDOR (Insecure Direct Object Reference)** | En operaciones de escritura (`POST /collectibles`, `POST /auctions`, `POST /new-post`, `POST /collectible/new-review`), el backend descarta cualquier `userId` o `authorId` enviado en el cuerpo de la petición y extrae obligatoriamente el identificador de seguridad autenticado desde el `SecurityContext` (`SecurityUtils.getRequiredCurrentUserId()`). | **RESUELTO** |
| **SQL Injection** | Exclusión total de consultas dinámicas por concatenación de cadenas. Uso exclusivo de Spring Data JPA con parámetros nombrados y `PreparedStatement` nativo. | **RESUELTO** |
| **Enumeración de Usuarios** | En el flujo de recuperación de contraseña (`POST /forgot-password`), la respuesta HTTP es siempre uniforme e idempotente con código `200 OK` y cuerpo vacío, independientemente de si el correo existe o no en la base de datos. | **RESUELTO** |
| **Fuerza Bruta en Contraseñas** | Hashing con BCrypt de 12 rondas de costo criptográfico (factor de trabajo de ~300ms por intento), resistiendo ataques de diccionario fuera de línea. | **RESUELTO** |
| **Falsificación de Peticiones en Sitios Cruzados (CSRF)** | Desactivado de forma justificada en `SecurityConfig`: el backend es completamente sin estado (`SessionCreationPolicy.STATELESS`), no genera `JSESSIONID` ni almacena credenciales en cookies implícitas del navegador. | **RESUELTO** |
| **Exposición de Secretos de JWT** | Parámetros configurables vía variables de entorno (`JWT_SECRET`, `SECURITY_JWT_EXPIRATION_MS`), con longitud mínima de 256 bits para HMAC-SHA. | **RESUELTO** |
| **Políticas CORS** | Configuración estricta de orígenes permitidos (`http://localhost:3000`, `http://127.0.0.1:3000`, `https://collectioneer.pe`), métodos HTTP explícitos y cabeceras limitadas. | **RESUELTO** |
| **Cabeceras de Protección del Navegador** | `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `X-XSS-Protection: 0` (según recomendaciones modernas de OWASP). | **RESUELTO** |

---

## 7. Evidencia de Pruebas y Verificación

### Cobertura de Pruebas en el Backend (`./mvnw clean test`)
- **Total de pruebas ejecutadas:** 68
- **Fallos:** 0
- **Errores:** 0
- **Omitidas:** 0
- **Tiempo de ejecución:** 15.6 segundos
- **Resultado:** `BUILD SUCCESS`

```
[INFO] Results:
[INFO] Tests run: 68, Failures: 0, Errors: 0, Skipped: 0
[INFO] ------------------------------------------------------------------------
[INFO] BUILD SUCCESS
[INFO] ------------------------------------------------------------------------
```

### Distribución de la Suite de Pruebas:
1. **Pruebas Unitarias de Dominio (Pure Java):**
   - `UserAccountTest`: Validación de regex de usernames, normalización a minúsculas, validación de formato RFC de emails, actualización segura de contraseñas e invariantes de nombre.
   - `CollectibleItemTest`: Rechazo de nombres en blanco, rechazo de precios negativos, vinculación y desvinculación a subastas activas, y recálculo atómico de `RatingStats`.
   - `AuctionTest`: Ciclo de vida de subastas, restricción de fechas límite pasadas, prohibición de autopuja por el subastador, incremento estrictamente mayor a la puja actual, y cierre de subasta.
   - `CommunityTest`: Creación con fundador como miembro inicial, control de duplicados en membresías e incremento de contador de publicaciones.
   - `ReviewTest`: Validación estricta de calificaciones en el intervalo `[1, 5]` y rechazo de contenidos vacíos.
2. **Pruebas de Casos de Uso de Aplicación (Mockito):**
   - `LoginUseCaseTest`: Emisión de JWT con credenciales válidas, rechazo de contraseñas incorrectas y manejo uniforme de usuarios inexistentes.
   - `RegisterUserUseCaseTest`: Detección y rechazo con `409 Conflict` de nombres de usuario o emails duplicados.
   - `PlaceBidUseCaseTest`: Registro de puja válida, persistencia atómica y propagación de excepciones de negocio.
   - `CreateCollectibleUseCaseTest`: Asignación forzada de pertenencia al usuario autenticado mitigando IDOR.
3. **Pruebas Arquitecturales (ArchUnit 1.3.0):**
   - `domainMustNotDependOnSpring`: El paquete `domain` tiene cero dependencias de `org.springframework.*`.
   - `domainMustNotDependOnJpa`: El paquete `domain` tiene cero dependencias de `jakarta.persistence.*`.
   - `domainMustNotDependOnInfrastructureOrInterfaces`: Independencia hexagonal absoluta del dominio.
   - `applicationMustNotDependOnInterfaces`: La capa de aplicación no depende de controladores web.
   - `controllersMustResideInInterfacesPackage`: Todos los controladores residen exclusivamente en `..interfaces.rest..`.
4. **Pruebas de Integración y Seguridad (Spring Boot MockMvc):**
   - `AuthControllerIntegrationTest`: Registro, inicio de sesión, verificación de formato RFC 9457 (`ProblemDetail`) en errores de autenticación y validación de campos.
   - `SecurityAndCatalogIntegrationTest`: Verificación de acceso público sin token a `/api/v1/collectibles`, rechazo `403` en peticiones no autenticadas, creación exitosa con token Bearer y respuesta `404 ProblemDetail`.
   - `LegacyEndpointsIntegrationTest`: Compatibilidad integral de endpoints consumidos por Next.js (`/collectibles`, `/auctions`, `/communities`, `/search/communities`, `/1/feed`, `/new-community`, `/new-post`).

### Verificación Frontend (`Web migracion`)
- **Suite Vitest:** 24/24 pruebas pasadas exitosamente (`npm test`).
- **Compilación de Producción Next.js 16:** 39/39 rutas estáticas y dinámicas compiladas exitosamente (`npm run build`).
- **Verificación E2E en Vivo:** Ciclo completo autenticado ejecutado contra el servidor Spring Boot en puerto 8080 (Login -> Crear Coleccionable -> Crear Subasta -> Registrar Puja con otro usuario -> Publicar Reseña -> Recálculo atómico verificado).

---

## 8. Guía de Ejecución y Despliegue

### Modo 1: Ejecución Local Rápida (Perfil `dev` con H2 en memoria y datos presembrados)
```bash
cd back
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```
*El backend iniciará en `http://localhost:8080`, presembrando automáticamente 5 usuarios de prueba, 4 gremios, 6 artículos coleccionables, 3 subastas activas con historial de pujas y publicaciones en el muro.*

### Modo 2: Ejecución con PostgreSQL y Migraciones Flyway
```bash
# 1. Iniciar base de datos PostgreSQL con Docker Compose
cd back
docker compose up -d postgres

# 2. Iniciar el backend con el perfil local
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

### Modo 3: Despliegue Completo con Docker Compose (Contenedor Backend + Base de Datos)
```bash
cd back
docker compose up -d --build
```

### Conectar el Frontend Next.js con el Backend Java Real
En el directorio `Web migracion/.env.local`:
```env
NEXT_PUBLIC_APP_URL=http://localhost:3000
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
NEXT_PUBLIC_USE_MOCKS=false
```
Luego iniciar el frontend:
```bash
cd "Web migracion"
npm run dev
```
La aplicación web en `http://localhost:3000` consumirá de forma transparente y directa el backend Spring Boot.

### Credenciales de Prueba Presembradas
- **Usuario Principal:** `collector_prime` (o correo `diego@collectioneer.art`) / Contraseña: `secret123`
- **Usuario Pujador:** `galaxy_builder` (o correo `builder@galaxy.art`) / Contraseña: `secret123`
- **Usuario Tasador:** `poke_vault` / Contraseña: `secret123`

---

## 9. Conclusión

El backend de Collectioneer ha sido completado con éxito, cumpliendo con cada uno de los estándares exigidos para sistemas de software de grado de producción. La arquitectura garantiza modularidad, seguridad, alta capacidad de mantenimiento y cero regresiones con el frontend preexistente.
