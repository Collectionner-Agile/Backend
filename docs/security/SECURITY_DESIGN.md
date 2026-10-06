# Security & Authentication Architecture — Collectioneer Backend

**Arquitecto / Rol:** Agent 05 — Security & Auth Architect  
**Marco de Referencia:** OWASP Top 10 (2021), OWASP Password Storage Cheat Sheet, NIST SP 800-63B, RFC 7519, RFC 9457  
**Stack de Seguridad:** Spring Security 6.x (Spring Boot 3.4.x), BCrypt (strength 12), JJWT 0.12.6, SecurityFilterChain.

---

## 1. Principios Rectores de Seguridad

1. **Defensa en Profundidad (Defense in Depth):**
   - La seguridad nunca se delega al frontend. Toda petición HTTP a recursos protegidos valida la firma del token JWT, la identidad del sujeto y sus permisos en el servidor.
2. **Zero Hardcoded Secrets:**
   - La clave secreta para la firma JWT y las contraseñas de base de datos se inyectan estrictamente desde variables de entorno (`JWT_SECRET`, `DATABASE_PASSWORD`).
   - El sistema valida en el arranque (`@PostConstruct` o `EnvironmentPostProcessor`) que `JWT_SECRET` tenga una entropía mínima de 256 bits (32 bytes). Si está ausente o es insegura, la aplicación detiene el inicio con fallo crítico.
3. **Protección contra Enumeración de Cuentas (Anti-Account Enumeration):**
   - En el endpoint de autenticación `POST /login`, las respuestas de error ante usuarios inexistentes y contraseñas erróneas son idénticas: código `401 Unauthorized` con el mensaje neutro `"Credenciales inválidas"`.
   - En el endpoint `POST /forgot-password`, el sistema responde siempre `200 OK` con el mensaje genérico `"Si existe una cuenta asociada a este correo, se han emitido instrucciones de recuperación"`, independientemente de si el correo existe o no en la base de datos.
4. **Almacenamiento Criptográfico de Contraseñas:**
   - Implementación de `BCryptPasswordEncoder(12)` recomendado por OWASP para entornos de producción. Cada hash incluye un salt aleatorio de 128 bits embebido, resistente a ataques por tablas arcoíris.
5. **Tokens de Recuperación Seguros (One-Time Token Hashing):**
   - El token generado para recuperación de contraseña consta de 32 bytes de alta entropía (`java.security.SecureRandom`) codificados en hexadecimal.
   - En la base de datos no se almacena el token en texto plano; se almacena su resumen SHA-256 (`token_hash`).
   - El token tiene vigencia estricta de 15 minutos y se marca como `used = true` tras su primer uso, impidiendo ataques de repetición (replay attacks).

---

## 2. Estrategia de Tokens JWT (RFC 7519)

### Estructura del Token
- **Algoritmo:** HMAC-SHA256 (`HS256`).
- **Headers:** `{"alg": "HS256", "typ": "JWT"}`
- **Claims Estándar:**
  - `sub`: Nombre de usuario (`username`)
  - `userId`: Identificador numérico del usuario (`Long`)
  - `role`: Rol del usuario (`ROLE_USER`, `ROLE_ADMIN`)
  - `iat`: Timestamp de emisión
  - `exp`: Timestamp de expiración
- **Duración (Lifetime):**
  - Token de acceso: 24 horas para desarrollo e integración local fluida, configurable mediante `SECURITY_JWT_EXPIRATION_MS`.
- **Filtro de Seguridad (`JwtAuthenticationFilter`):**
  - Intercepta cada petición entrante, extrae el header `Authorization: Bearer <token>`, valida la firma criptográfica y fecha de expiración, y establece el `UsernamePasswordAuthenticationToken` en el `SecurityContextHolder`.

---

## 3. Matriz de Autorización de Rutas (RBAC & Endpoint Protection)

| Endpoint | Método | Requisito de Seguridad | Regla de Autorización |
|---|---|---|---|
| `/login`, `/api/v1/auth/login` | POST | Pública | `permitAll()` |
| `/register-user`, `/api/v1/auth/register` | POST | Pública | `permitAll()` |
| `/forgot-password`, `/api/v1/auth/forgot-password` | POST | Pública | `permitAll()` |
| `/change-password`, `/api/v1/auth/reset-password` | POST | Pública | `permitAll()` |
| `/api/v1/auth/me` | GET | Autenticada | `isAuthenticated()` |
| `/user/{id}`, `/api/v1/users/{id}` | GET | Pública / Autenticada | `permitAll()` |
| `/collectibles`, `/api/v1/collectibles` | GET | Pública | `permitAll()` |
| `/collectibles/{id}`, `/api/v1/collectibles/{id}` | GET | Pública | `permitAll()` |
| `/collectibles`, `/api/v1/collectibles` | POST | Autenticada | `hasRole('ROLE_USER')` (El `ownerId` se extrae del token autenticado) |
| `/media`, `/api/v1/media` | GET | Pública | `permitAll()` |
| `/upload-media`, `/api/v1/media/upload` | POST | Autenticada | `hasRole('ROLE_USER')` |
| `/auctions`, `/api/v1/auctions` | GET | Pública | `permitAll()` |
| `/auctions/{id}`, `/api/v1/auctions/{id}` | GET | Pública | `permitAll()` |
| `/auctions`, `/api/v1/auctions` | POST | Autenticada | `hasRole('ROLE_USER')` + Ownership check (Solo el dueño de la pieza puede subastarla) |
| `/auctions/bids`, `/api/v1/auctions/{id}/bids` | POST | Autenticada | `hasRole('ROLE_USER')` (El subastador no puede auto-ofertarse) |
| `/communities`, `/api/v1/communities` | GET | Pública | `permitAll()` |
| `/communities/{userId}` | GET | Pública / Autenticada | `permitAll()` |
| `/search/communities` | GET | Pública | `permitAll()` |
| `/new-community`, `/api/v1/communities` | POST | Autenticada | `hasRole('ROLE_USER')` |
| `/join-community`, `/api/v1/communities/{id}/join` | POST | Autenticada | `hasRole('ROLE_USER')` |
| `/{communityId}/feed`, `/api/v1/communities/{id}/feed` | GET | Pública | `permitAll()` |
| `/community/{communityId}/search` | GET | Pública | `permitAll()` |
| `/new-post`, `/api/v1/posts` | POST | Autenticada | `hasRole('ROLE_USER')` |
| `/posts/{id}`, `/api/v1/posts/{id}` | GET | Pública | `permitAll()` |
| `/collectible/{id}/comments`, `/post/{id}/comments` | GET | Pública | `permitAll()` |
| `/collectible/{id}/comments`, `/post/{id}/comment` | POST | Autenticada | `hasRole('ROLE_USER')` |
| `/collectible/{id}/reviews` | GET | Pública | `permitAll()` |
| `/collectible/new-review` | POST | Autenticada | `hasRole('ROLE_USER')` (1 reseña por usuario por pieza) |
| `/actuator/health` | GET | Pública | `permitAll()` |
| `/actuator/**` | ANY | Restringida | `hasRole('ROLE_ADMIN')` o restringido a IP interna |
| `/swagger-ui/**`, `/v3/api-docs/**` | GET | Pública | `permitAll()` |

---

## 4. Mitigación contra Inseguridades OWASP Identificadas

1. **IDOR / Broken Object-Level Authorization (BOLA):**
   - Aunque el cliente envíe `userId` o `authorId` en el JSON de solicitud, el backend descarta o valida rigurosamente que el ID coincida con el `userId` autenticado en el token JWT. Esto neutraliza de raíz cualquier ataque de suplantación de identidad.
2. **Cross-Site Scripting (XSS) y Sanitización:**
   - Los títulos y descripciones pasan por validación estricta `@NotBlank`, `@Size` y los DTOs se serializan mediante Jackson con codificación segura.
3. **Cabeceras de Seguridad HTTP (Security Headers):**
   - `X-Content-Type-Options: nosniff`
   - `X-Frame-Options: DENY`
   - `Referrer-Policy: strict-origin-when-cross-origin`
   - `Content-Security-Policy: default-src 'self'`
4. **CORS Restringido:**
   - No se permite comodín universal `*` con credenciales. Los orígenes admitidos se leen desde la variable `CORS_ALLOWED_ORIGINS`.
