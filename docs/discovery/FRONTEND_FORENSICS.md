# Frontend Forensics Analysis: Collectioneer Web Platform

**Investigador / Rol:** Agent 01 — Frontend Forensics Analyst  
**Fecha de Análisis:** 2026-09-25  
**Repositorio Base:** `Web migracion/` (Next.js 16 + React 19 + TypeScript + Tailwind CSS v4)  
**Objetivo:** Extracción exhaustiva de requerimientos, tipos, contratos, estados, flujos y almacenamiento del frontend sin asumir suposiciones externas.

---

## 1. Stack Tecnológico del Frontend

| Componente | Especificación / Librería | Versión | Evidencia |
|---|---|---|---|
| **Framework Base** | Next.js (App Router, Server Components + SSR) | 16.3.4 | `package.json` L21 |
| **Biblioteca UI** | React / React DOM | 19.2.8 | `package.json` L23-24 |
| **Lenguaje** | TypeScript (Strict mode) | 5.x | `package.json` L44, `tsconfig.json` |
| **Gestión de Formularios** | `react-hook-form` + `@hookform/resolvers` | ^7.87.0 / ^5.9.1 | `package.json` L15, L25 |
| **Validación de Schemas** | `zod` | ^3.25.76 | `package.json` L27 |
| **Internacionalización** | `next-intl` (`es` por defecto, `en` alternativo) | ^4.14.2 | `package.json` L22, `src/i18n/` |
| **Gestión de Estado** | `zustand` (instalado), estado reactivo local + hooks | ^5.0.15 | `package.json` L28 |
| **Estilos y Tokens** | Tailwind CSS v4 con variables CSS y tema dual | ^4.x | `package.json` L43 |
| **Testing** | Vitest + React Testing Library + Playwright | 5.0.0 / 1.63.0 | `package.json` L32, L45 |

---

## 2. Inventario de Páginas y Rutas Web

Todas las rutas públicas residen bajo el segmento de localización `/[locale]` (`/es/...` o `/en/...` con rewrite transparente):

| Ruta Web | Archivo Fuente | Propósito y Naturaleza | Consumo de Backend / Estado |
|---|---|---|---|
| `/` (`/[locale]`) | `src/app/[locale]/page.tsx` | Home institucional: Hero, piezas destacadas, subastas activas, comunidades, CTA. | `GET /collectibles`, `GET /auctions`, `GET /communities` |
| `/auth/login` | `src/app/[locale]/auth/login/page.tsx` | Formulario de autenticación por usuario y contraseña. | `POST /login` -> `{ token, userId }` |
| `/auth/register` | `src/app/[locale]/auth/register/page.tsx` | Formulario de alta: nombre, usuario, email, password (mín 6 chars). | `POST /register-user` -> `{ token, user: { id } }` |
| `/auth/forgot-password` | `src/app/[locale]/auth/forgot-password/page.tsx` | Solicitud de código/token de recuperación por email. | `POST /forgot-password` -> `{ email }` |
| `/auth/change-password` | `src/app/[locale]/auth/change-password/page.tsx` | Restablecimiento de contraseña con token recibido. | `POST /change-password` -> `{ username, newPassword, recoveryToken }` |
| `/profile` | `src/app/[locale]/profile/page.tsx` | Bóveda del coleccionista, historial de subastas, ajustes de seguridad. | `GET /user/{id}`, `GET /collectibles`, `GET /auctions` |
| `/marketplace` | `src/app/[locale]/marketplace/page.tsx` | Catálogo general de piezas con filtros de categoría y precio. | `GET /collectibles?category=...` |
| `/marketplace/[id]` | `src/app/[locale]/marketplace/[id]/page.tsx` | Ficha técnica de la pieza, galería, reviews, comentarios y modal para convertir a subasta. | `GET /collectibles/{id}`, `GET /collectible/{id}/comments`, `GET /collectible/{id}/reviews`, `POST /auctions` |
| `/collectibles/new` | `src/app/[locale]/collectibles/new/page.tsx` | Formulario para registrar nueva pieza con multimedia, valor y metadatos. | `POST /collectibles`, `POST /upload-media` |
| `/auctions` | `src/app/[locale]/auctions/page.tsx` | Directorio de subastas en curso con conteo regresivo. | `GET /auctions` |
| `/auctions/[id]` | `src/app/[locale]/auctions/[id]/page.tsx` | Subasta en vivo con reloj regresivo, historial de pujas y terminal para pujar. | `GET /auctions/{id}`, `POST /auctions/bids` |
| `/communities` | `src/app/[locale]/communities/page.tsx` | Directorio y buscador reactivo de comunidades. | `GET /communities`, `GET /search/communities?SearchTerm=...` |
| `/communities/new` | `src/app/[locale]/communities/new/page.tsx` | Formulario para fundar nueva comunidad temática. | `POST /new-community` -> `{ id }` |
| `/communities/[id]` | `src/app/[locale]/communities/[id]/page.tsx` | Muro de la comunidad, feed polimórfico filtrable, botón unirse y creador de posts. | `GET /{communityId}/feed`, `POST /join-community`, `POST /new-post` |
| `/posts/[id]` | `src/app/[locale]/posts/[id]/page.tsx` | Lectura de artículo/debate con comentarios anidados. | `GET /posts/{id}`, `GET /post/{id}/comments`, `POST /post/{id}/comment` |
| `/ai/condition` | `src/app/[locale]/ai/condition/page.tsx` | Laboratorio de inspección visual de autenticidad y desgaste. | Proxy `/api/ai/condition` |
| `/terms`, `/privacy`, `/cookies` | `src/app/[locale]/...` | Páginas estáticas legales y de consentimiento. | Estático / LocalStorage de consentimiento |

---

## 3. Capa de Servicios y Clientes de API

En `src/services/api/`:
- **`client.ts`**: Cliente HTTP base mediante `fetch`.
  - Configuración de cabeceras: `Content-Type: application/json`, `Accept: application/json`, `Authorization: Bearer <token>`.
  - Almacena token en memoria (`inMemoryToken`) y sincroniza con `localStorage.getItem('collectioneer_token')` y `collectioneer_userId`.
  - Timeout de 6 segundos configurable mediante `AbortController`.
  - Manejo de fallos con fallback a fixtures si `NEXT_PUBLIC_USE_MOCKS !== 'false'`.
- **`auth.ts`**: Encapsula autenticación (`login`, `register`, `forgotPassword`, `changePassword`, `getUserData`, `logout`).
- **`collectibles.ts`**: Consulta de catálogo, detalle individual, creación y carga de multimedia (`/collectibles`, `/media`, `/upload-media`).
- **`auctions.ts`**: Consulta de subastas abiertas, detalle con pujas, creación de subasta y registro de nueva oferta (`/auctions`, `/auctions/bids`).
- **`communities.ts`**: Listado de comunidades, comunidades del usuario, creación, suscripción y feed polimórfico (`/communities`, `/new-community`, `/join-community`, `/{communityId}/feed`).
- **`posts.ts`**: Obtención de publicación individual y creación de nuevo post en comunidad (`/posts/{id}`, `/new-post`).
- **`comments.ts`**: Comentarios en coleccionables, comentarios en publicaciones y reseñas calificadas (1-5 estrellas) en coleccionables (`/collectible/{id}/comments`, `/post/{id}/comment`, `/collectible/{id}/reviews`, `/collectible/new-review`).

---

## 4. Modelos de Datos y Tipos Identificados

Ubicación: `src/types/index.ts`

### 1. `User`
- `id`: number (int64)
- `username`: string
- `email`: string
- `name`: string
- `avatarUrl`?: string
- `bio`?: string
- `location`?: string
- `memberSince`?: string (fecha o formato 'Mes Año')

### 2. `Collectible`
- `id`: number
- `name`: string
- `ownerId`: number
- `ownerName`?: string
- `value`: number (precio o valor estimado en Soles / PEN)
- `description`: string
- `isLinkedToProcess`: boolean (indica si está actualmente en subasta, venta o intercambio)
- `auctionId`?: number | null
- `saleId`?: number | null
- `exchangeId`?: number | null
- `rating`: number (promedio 1.0 a 5.0)
- `reviewCount`: number (conteo entero)
- `createdAt`: string (ISO 8601)
- `updatedAt`?: string | null (ISO 8601)
- `category`?: string (ej: "Videojuegos Retro", "Lego & Sets", "TCG & Cartas", "Relojería Vintage")
- `eraYear`?: number (ej: 1998, 2019)
- `conditionEstimated`?: number (puntuación estimada 1.0 a 10.0)
- `completeness`?: string[] (lista de componentes: "Caja original", "Manual", etc.)
- `media`?: Media[]
- `primaryImageUrl`?: string

### 3. `Auction`
- `id`: number
- `communityId`: number
- `auctioneerId`: number
- `auctioneerName`?: string
- `collectibleId`: number
- `collectibleName`?: string
- `collectibleImage`?: string
- `startingPrice`: number
- `currentHighestBid`?: number
- `bidCount`?: number
- `deadline`: string (ISO 8601 timestamp de cierre)
- `isOpen`: boolean
- `createdAt`: string (ISO 8601)
- `updatedAt`: string (ISO 8601)
- `bids`?: Bid[]

### 4. `Bid`
- `id`: number
- `auctionId`: number
- `amount`: number (debe ser estrictamente mayor que `currentHighestBid` o `startingPrice`)
- `bidderId`?: number
- `bidderName`?: string
- `createdAt`: string (ISO 8601)

### 5. `Community`
- `id`: number
- `name`: string
- `description`: string
- `imageUrl`?: string
- `memberCount`?: number
- `postCount`?: number
- `isJoined`?: boolean

### 6. `Post`
- `id`: number
- `title`: string
- `content`: string (Markdown estructurado)
- `authorId`: number
- `authorName`?: string
- `authorAvatar`?: string
- `communityId`?: number
- `createdAt`: string (ISO 8601)
- `updatedAt`?: string (ISO 8601)
- `likesCount`?: number
- `commentsCount`?: number

### 7. `Comment`
- `id`: number
- `authorId`: number
- `authorName`: string
- `body`: string
- `profileURI`?: string
- `createdAt`?: string (ISO 8601)

### 8. `Review`
- `id`: number
- `userId`: number
- `userName`?: string
- `collectibleId`: number
- `content`: string
- `rating`: number (rango entero 1 a 5)
- `createdAt`: string (ISO 8601)
- `updatedAt`?: string (ISO 8601)

### 9. `Media`
- `id`: number
- `uploaderId`: number
- `mediaName`: string
- `mediaURL`: string
- `createdAt`: string (ISO 8601)
- `updatedAt`?: string

### 10. `FeedItem` (Agregado Polimórfico del Muro)
- `id`: number
- `title`: string
- `description`: string
- `createdAt`: string (ISO 8601)
- `username`: string
- `userId`: number
- `communityId`: number
- `communityName`: string
- `itemType`: 'collectible' | 'post' | 'auction' | 'sale' | 'exchange' | 'any' | 'favourite'
- `imageUrl`?: string
- `value`?: number
- `rating`?: number

---

## 5. Matriz de Requerimientos Frontend / Backend

| Frontend Feature | Archivo de Origen | Acción de Usuario / Sistema | Datos Enviados | Datos Recibidos | Backend Endpoint Requerido | Estado Actual en Web |
|---|---|---|---|---|---|---|
| **Iniciar Sesión** | `src/app/[locale]/auth/login/page.tsx` | Login con credenciales | `{ username, password }` | `{ token, userId }` | `POST /login` | Con fallback a mock si falla o mocks activos |
| **Registro de Usuario** | `src/app/[locale]/auth/register/page.tsx` | Alta de cuenta nueva | `{ email, name, password, username }` | `{ token, user: { id } }` | `POST /register-user` | Mock o Azure |
| **Recuperar Contraseña** | `src/app/[locale]/auth/forgot-password/page.tsx` | Solicitar código de recuperación | `{ email }` | HTTP 200 (void) | `POST /forgot-password` | Simulado / Azure |
| **Cambiar Contraseña con Token** | `src/app/[locale]/auth/change-password/page.tsx` | Restablecer clave olvidada | `{ username, newPassword, recoveryToken }` | HTTP 200 (void) | `POST /change-password` | Simulado / Azure |
| **Perfil de Usuario** | `src/app/[locale]/profile/page.tsx` | Ver perfil propio | `userId` (en URL o sesión) | `User` (id, username, email, name, avatarUrl, bio...) | `GET /user/{id}` | Mock / Azure |
| **Listado de Coleccionables** | `src/app/[locale]/marketplace/page.tsx` | Ver catálogo general y filtrar | Query opcional `?category=...` | `Collectible[]` | `GET /collectibles` | Mock / Azure |
| **Detalle de Coleccionable** | `src/app/[locale]/marketplace/[id]/page.tsx` | Ver ficha técnica por ID | ID numérico en path | `Collectible` | `GET /collectibles/{id}` | Mock / Azure |
| **Crear Coleccionable** | `src/app/[locale]/collectibles/new/page.tsx` | Registrar pieza | `{ communityId, name, description, userId, value, category, eraYear, primaryImageUrl }` | `Collectible` creado | `POST /collectibles` | Mock / Azure |
| **Carga de Medios** | `src/services/api/collectibles.ts` | Subir foto | `{ mediaName, content, contentType, attachedToId, attachedToType }` | HTTP 200 | `POST /upload-media` | Mock / Azure |
| **Obtener Medios de Pieza** | `src/services/api/collectibles.ts` | Galería de pieza | Query `?ElementId={id}&ElementType=collectible` | `Media[]` | `GET /media` | Mock / Azure |
| **Listar Subastas** | `src/app/[locale]/auctions/page.tsx` | Ver subastas activas | Ninguno | `Auction[]` | `GET /auctions` | Mock / Azure |
| **Detalle de Subasta** | `src/app/[locale]/auctions/[id]/page.tsx` | Ver subasta por ID | ID en path | `Auction` | `GET /auctions/{id}` | Mock / Azure |
| **Crear Subasta** | `src/features/collectibles/product-detail-view.tsx` | Poner pieza en subasta | `{ communityId, auctioneerId, collectibleId, startingPrice, deadline }` | `Auction` creado | `POST /auctions` | Mock / Azure |
| **Enviar Puja (Bid)** | `src/features/auctions/auction-detail-view.tsx` | Ofertar en subasta activa | `{ auctionId, amount, userId }` | `Bid` registrado | `POST /auctions/bids` | Mock / Azure |
| **Listar Comunidades** | `src/app/[locale]/communities/page.tsx` | Ver directorio | Ninguno | `Community[]` | `GET /communities` | Mock / Azure |
| **Comunidades del Usuario** | `src/services/api/communities.ts` | Filtrar gremios suscritos | `userId` en path | `Community[]` | `GET /communities/{userId}` | Mock / Azure |
| **Buscar Comunidades** | `src/services/api/communities.ts` | Búsqueda por término | `?SearchTerm={query}` | `Community[]` | `GET /search/communities` | Mock / Azure |
| **Fundar Comunidad** | `src/app/[locale]/communities/new/page.tsx` | Crear gremio nuevo | `{ name, description, userId }` | `{ id }` | `POST /new-community` | Mock / Azure |
| **Unirse a Comunidad** | `src/features/communities/community-wall-view.tsx` | Suscribirse a gremio | `{ communityId, userId }` | HTTP 200 | `POST /join-community` | Mock / Azure |
| **Feed de Comunidad** | `src/app/[locale]/communities/[id]/page.tsx` | Obtener muro unificado | `communityId` en path | `FeedItem[]` | `GET /{communityId}/feed` | Mock / Azure |
| **Buscar en Feed** | `src/services/api/communities.ts` | Búsqueda en el muro | `?query={query}` | `FeedItem[]` | `GET /community/{communityId}/search` | Mock / Azure |
| **Crear Publicación (Post)** | `src/features/communities/community-wall-view.tsx` | Publicar debate en muro | `{ title, content, communityId, authorId }` | `Post` creado | `POST /new-post` | Mock / Azure |
| **Detalle de Publicación** | `src/app/[locale]/posts/[id]/page.tsx` | Leer post por ID | ID en path | `Post` | `GET /posts/{id}` | Mock / Azure |
| **Comentarios de Coleccionable** | `src/services/api/comments.ts` | Ver comentarios de pieza | ID en path | `Comment[]` | `GET /collectible/{id}/comments` | Mock / Azure |
| **Comentar en Coleccionable** | `src/features/collectibles/product-detail-view.tsx` | Agregar comentario a pieza | `{ authorId, content }` | `Comment` creado | `POST /collectible/{id}/comments` | Mock / Azure |
| **Comentarios de Post** | `src/services/api/comments.ts` | Ver respuestas a debate | ID en path | `Comment[]` | `GET /post/{id}/comments` | Mock / Azure |
| **Comentar en Post** | `src/features/posts/post-detail-view.tsx` | Responder a debate | `{ authorId, content }` | `Comment` creado | `POST /post/{id}/comment` | Mock / Azure |
| **Reseñas de Coleccionable** | `src/services/api/comments.ts` | Ver reviews con estrellas | ID en path | `Review[]` | `GET /collectible/{id}/reviews` | Mock / Azure |
| **Publicar Reseña** | `src/features/collectibles/product-detail-view.tsx` | Calificar pieza (1-5 estrellas) | `{ reviewerId, collectibleId, content, rating }` | `Review` creada | `POST /collectible/new-review` | Mock / Azure |

---

## 6. Manejo de Estado Local y Almacenamiento Frontend

1. **`collectioneer_token`**: Token de autenticación JWT guardado en `localStorage`. Inyectado en `Authorization: Bearer <token>`.
2. **`collectioneer_userId`**: ID numérico del usuario activo guardado en `localStorage`. Usado como identidad en las peticiones que envían `userId`/`authorId`.
3. **`collectioneer_favorites`**: Array JSON en `localStorage` de formato `[{ id: number, type: 'collectible' | 'post' | 'auction' }]` para marcar elementos como guardados/favoritos y filtrar en el tab de favoritos sin requerir endpoint exclusivo si no está autenticado.

---

## 7. Inconsistencias y Hallazgos Forenses en el Código Existente

1. **Inconsistencia de Nomenclatura en Rutas y Verbos de Backend Original:**
   - La API original de Azure no sigue un estándar REST unificado puro:
     - Tiene rutas de acción en kebab-case: `/register-user`, `/new-community`, `/join-community`, `/new-post`, `/upload-media`, `/collectible/new-review`.
     - Tiene rutas con plural: `/collectibles`, `/auctions`, `/communities`, `/posts`.
     - Tiene rutas con singular: `/user/{id}`, `/collectible/{id}/comments`, `/post/{id}/comment`.
     - Para la creación de comentarios en posts usa `/post/{id}/comment` (singular), mientras que para coleccionables usa `/collectible/{id}/comments` (plural).
   - **Solución Estratégica:** El backend profesional debe soportar el contrato exacto que el cliente frontend ya utiliza (para compatibilidad total sin romper clientes existentes), y a la vez ofrecer endpoints canónicos RESTful estructurados bajo `/api/v1/...`.
2. **Seguridad e Inyecciones de Identidad (`userId` en el Payload):**
   - El cliente frontend envía `{ userId }` o `{ authorId }` explícito en los payloads (`POST /collectibles`, `POST /new-community`, `POST /new-post`, `POST /auctions/bids`).
   - En un backend profesional y seguro, el usuario debe extraerse del contexto de seguridad (el token JWT autenticado) para prevenir ataques de suplantación de identidad (IDOR / Broken Object Level Authorization). Sin embargo, se debe tolerar la presencia del campo en el cuerpo para no romper el contrato frontend.
3. **Cálculo de Rating y Reviews:**
   - Cuando se registra una nueva reseña (`POST /collectible/new-review`), el backend debe recalcular de forma transaccional el `rating` promedio y el `reviewCount` en el coleccionable asociado, garantizando consistencia.
4. **Validación de Subasta y Pujas Concurrente:**
   - La regla de puja exige que `amount` sea estrictamente mayor que `currentHighestBid` (o `startingPrice` si no hay pujas previas), y la subasta debe encontrarse abierta (`isOpen == true` y fecha actual `< deadline`).
   - Esto requiere control de concurrencia en la base de datos (bloqueo pesimista u optimista) para evitar que dos pujadores registren la misma oferta simultáneamente.

---

## Conclusión de la Fase de Forenses
El análisis forense está 100% documentado a partir del código real del proyecto. No se inventaron propiedades ni entidades ajenas. Se procede a la Fase 3: API Contract Discovery.
