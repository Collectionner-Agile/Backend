# Collectioneer Backend — Professional Java 21 / Spring Boot 3.4.x

Backend profesional de grado empresarial para la plataforma de coleccionismo y subastas **Collectioneer**, desarrollado siguiendo los principios de **Domain-Driven Design (DDD)**, **Modular Monolith** y **Arquitectura Hexagonal (Puertos y Adaptadores)**.

---

## 🌟 Características Principales

- **Java 21 LTS** con Virtual Threads / Pattern Matching / Records.
- **Spring Boot 3.4.3** y **Spring Security 6** (Stateless Bearer JWT HS512 / BCrypt costo 12).
- **Control de Errores Global RFC 9457 (`ProblemDetail`)** para respuestas semánticas uniformes.
- **Soporte de Contrato Dual**:
  - Rutas RESTful canónicas bajo `/api/v1/*` documentadas en OpenAPI / Swagger UI.
  - Endpoints de compatibilidad directa legacy (`/login`, `/register-user`, `/collectibles`, `/auctions`, `/communities`, `/{id}/feed`, `/new-post`, etc.) para integración transparente y plug-and-play con el frontend Next.js 16 (`Web migracion`).
- **Concurrencia Optimista (`@Version`)** en el agregador `Auction` para proteger contra colisiones en subastas concurrentes.
- **Compra y venta a precio fijo (HU05, `/api/v1/sales`, V17)**: el dueño pone la pieza en venta; quien compra la reserva (no la propia ni una ya tomada, `SALE_NOT_AVAILABLE` / `SELF_PURCHASE_FORBIDDEN`); el vendedor confirma la entrega y el comprador la recepción, y con ambas la venta queda `completed` y la pieza pasa al comprador. Se puede anular antes de cualquier confirmación. Sin pasarela de pago: la plataforma registra la operación, no cobra. Notificaciones `SALE_*` a la otra parte.
- **Persistencia Robusta**: PostgreSQL 16 con migraciones versionadas de Flyway (`V1__initial_schema.sql`, `V2__seed_dev_data.sql`).
- **Semillero de Datos de Desarrollo (`DevDataSeeder`)**: Datos precargados en perfiles locales/dev (5 usuarios, 4 comunidades, 6 coleccionables, 3 subastas con pujas activas y publicaciones).
- **Suite de Pruebas Exhaustiva (68 pruebas automáticas)**: Pruebas unitarias de dominio puro, casos de uso Mockito, reglas arquitecturales ArchUnit e integración MockMvc con base de datos H2 en modo PostgreSQL.

---

## 📁 Estructura del Proyecto

```
back/
├── pom.xml                                   # Configuración de dependencias Maven
├── mvnw / mvnw.cmd                           # Maven Wrapper
├── Dockerfile                                # Build multi-stage optimizado
├── docker-compose.yml                        # Orquestación de Backend + PostgreSQL
├── docs/                                     # Documentación de ingeniería y forense
│   ├── discovery/
│   │   ├── FRONTEND_FORENSICS.md             # Hallazgos de rutas, tipos y servicios frontend
│   │   └── API_CONTRACT_MATRIX.md            # Matriz de 30 contratos de API
│   ├── architecture/
│   │   ├── BOUNDED_CONTEXTS.md               # Definición y límites de contextos
│   │   ├── DOMAIN_MODEL.md                   # Modelos de dominio e invariantes
│   │   └── adr/                              # ADRs 0001 a 0004
│   ├── database/
│   │   └── ERD.md                            # Diagrama entidad-relación y diccionario
│   ├── security/
│   │   └── SECURITY_DESIGN.md                # Diseño de seguridad OWASP y RBAC
│   ├── IMPLEMENTATION_LOG.md                 # Bitácora de cambios y pruebas
│   └── FINAL_BACKEND_REPORT.md               # Informe técnico final de entrega
└── src/
    ├── main/
    │   ├── java/pe/collectioneer/
    │   │   ├── identity/                     # Bounded Context: Identidad y Seguridad
    │   │   ├── catalog/                      # Bounded Context: Catálogo de Coleccionables
    │   │   ├── auction/                      # Bounded Context: Subastas y Pujas
    │   │   ├── community/                    # Bounded Context: Gremios y Feed
    │   │   ├── social/                       # Bounded Context: Posts, Comentarios y Reseñas
    │   │   └── shared/                       # Shared Kernel: Seguridad, Errores y Excepciones
    │   └── resources/
    │       ├── application.yml               # Configuración base
    │       ├── application-dev.yml           # Perfil de desarrollo H2 standalone
    │       ├── application-local.yml         # Perfil local con PostgreSQL
    │       └── db/migration/                 # Migraciones Flyway V1 y V2
    └── test/                                 # 68 pruebas automáticas (Unit, Slice, ArchUnit)
```

---

## 🚀 Inicio Rápido

### Prerrequisitos
- **Java 21 LTS** (`java -version`)
- Opcional: **Docker** (para PostgreSQL local o contenedor)

### Opción 1: Ejecución Local Rápida (Perfil `dev` con H2 en memoria)
Ideal para desarrollo ágil y conexión inmediata con el frontend sin necesidad de levantar contenedores de base de datos:
```bash
cd back
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```
*El backend iniciará en `http://localhost:8080` y sembrará automáticamente datos de prueba completos.*

### Opción 2: Ejecución con PostgreSQL y Flyway
```bash
cd back
# Levantar base de datos PostgreSQL
docker compose up -d postgres

# Ejecutar el backend contra PostgreSQL
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

### Opción 3: Construcción y Ejecución del Contenedor Docker Completo
```bash
cd back
docker compose up -d --build
```

---

## 🧪 Ejecución de Pruebas

Para ejecutar la suite de 68 pruebas automatizadas:
```bash
cd back
./mvnw clean test
```

Para empaquetar y verificar el JAR ejecutable de producción:
```bash
./mvnw clean verify
```

---

## 🔗 Integración con el Frontend (`Web migracion`)

1. En el directorio `/Volumes/Universidad/Agile/Codigo/Web migracion`, configure o verifique el archivo `.env.local`:
```env
NEXT_PUBLIC_APP_URL=http://localhost:3000
NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
NEXT_PUBLIC_USE_MOCKS=false
```

2. Inicie la aplicación web de Next.js:
```bash
cd "Web migracion"
npm run dev
```

3. Abra `http://localhost:3000` en su navegador. La aplicación web consumirá el backend Java real.

### Credenciales de Acceso de Prueba
- **Usuario Principal:** `collector_prime` (Email: `diego@collectioneer.art`) / Contraseña: `secret123`
- **Usuario Pujador:** `galaxy_builder` (Email: `builder@galaxy.art`) / Contraseña: `secret123`
- **Usuario Tasador:** `poke_vault` (Email: `vault@poke.art`) / Contraseña: `secret123`

---

## 📖 Documentación Interactiva de la API

Cuando el backend se encuentre en ejecución, acceda a:
- **Swagger UI:** [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **OpenAPI v3 Spec:** [http://localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs)
- **Actuator Health:** [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
