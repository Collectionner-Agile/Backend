# API Contract Matrix — Collectioneer Backend

**Analista / Rol:** Agent 02 — API Contract Analyst  
**Documento Fuente:** `/back/docs/discovery/FRONTEND_FORENSICS.md`  
**Objetivo:** Especificación contractual exhaustiva de cada endpoint consumido o esperado por la aplicación web, incluyendo validaciones en boundary, códigos HTTP, compatibilidad de campos y resolución de inconsistencias.

---

## 1. Resolución de Incompatibilidades y Normalización

1. **Nombre de Usuario y Nombres Personales:**
   - En `User`, el frontend maneja `name` (Nombre completo, ej: "Diego Soto") y `username` (Nombre de usuario/handle, ej: "collector_prime").
   - En algunos lugares del feed se presenta `username` y en otros `authorName` o `ownerName`.
   - **Resolución:** El contrato de respuesta siempre expondrá `name` y `username` en el objeto `User`, y en coleccionables/posts/subastas/comentarios se proveerá tanto el identificador del autor (`authorId`/`ownerId`/`auctioneerId`) como su nombre legible (`authorName`/`ownerName`/`auctioneerName`) para evitar renders vacíos en cualquier componente.

2. **Rutas Clásicas de Azure vs Estándar RESTful `/api/v1`:**
   - La aplicación frontend actual apunta tanto a rutas raíz directas (`/login`, `/register-user`, `/collectibles`, `/auctions`, `/communities`, `/posts/{id}`) como a parámetros de búsqueda específicos.
   - **Resolución:** El backend implementará una arquitectura con soporte dual:
     - Endpoints de compatibilidad directa (ej. `POST /login`, `POST /register-user`, `GET /collectibles`, `POST /new-post`, etc.) para garantizar integración inmediata 100% plug-and-play con el frontend actual sin requerir cambios agresivos en el código existente.
     - Endpoints canónicos RESTful bajo `/api/v1/...` documentados en OpenAPI para el estándar empresarial de largo plazo.

3. **Inconsistencias de Tipo en Parámetros (`communityId` en `/join-community`):**
   - En `communities.ts` L97 se envía `communityId: String(communityId)`.
   - **Resolución:** El DTO de solicitud deserializará `communityId` aceptando tanto formato número como formato String para máxima resiliencia.

---

## 2. Matriz Maestra de Contratos API

| # | Feature | Method | Endpoint | Auth Requerida | Roles | Request Body / Params | Response Body / Schema | Códigos HTTP | Paginación / Filtros | Boundary Validation | Frontend Consumer |
|---|---|---|---|---|---|---|---|---|---|---|---|
| **01** | Login | `POST` | `/login` (y `/api/v1/auth/login`) | Pública | Cualquiera | `{"username": "string", "password": "string"}` | `{"token": "jwt_string", "userId": 1, "username": "string", "email": "string"}` | `200 OK`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank username`<br>`@NotBlank password` | `authApi.login()` (`login/page.tsx`) |
| **02** | Registro | `POST` | `/register-user` (y `/api/v1/auth/register`) | Pública | Cualquiera | `{"email": "string", "name": "string", "password": "string", "username": "string"}` | `{"token": "jwt_string", "user": {"id": 1, "username": "string", "email": "string", "name": "string"}}` | `201 Created`<br>`400 Bad Request`<br>`409 Conflict` | N/A | `@Email @NotBlank email`<br>`@NotBlank @Size(min=2, max=100) name`<br>`@NotBlank @Size(min=8) password`<br>`@NotBlank @Size(min=3, max=30) username` | `authApi.register()` (`register/page.tsx`) |
| **03** | Olvido de Contraseña | `POST` | `/forgot-password` (y `/api/v1/auth/forgot-password`) | Pública | Cualquiera | `{"email": "string"}` | `{}` (Respuesta genérica uniforme anti-enumeración) | `200 OK`<br>`400 Bad Request` | N/A | `@Email @NotBlank email` | `authApi.forgotPassword()` (`forgot-password/page.tsx`) |
| **04** | Restablecer Contraseña | `POST` | `/change-password` (y `/api/v1/auth/reset-password`) | Pública | Cualquiera | `{"username": "string", "newPassword": "string", "recoveryToken": "string"}` | `{}` | `200 OK`<br>`400 Bad Request`<br>`404 Not Found` | N/A | `@NotBlank username`<br>`@Size(min=8) newPassword`<br>`@NotBlank recoveryToken` | `authApi.changePassword()` (`change-password/page.tsx`) |
| **05** | Obtener Perfil de Usuario | `GET` | `/user/{id}` (y `/api/v1/users/{id}`) | Pública / Bearer | USER, ADMIN | Path param: `id` (Long) | `{"id": 1, "username": "string", "email": "string", "name": "string", "avatarUrl": "string", "bio": "string", "location": "string", "memberSince": "string"}` | `200 OK`<br>`404 Not Found` | N/A | `@Positive id` | `authApi.getUserData()` (`profile/page.tsx`) |
| **06** | Usuario Actual (`/me`) | `GET` | `/api/v1/auth/me` | Bearer Token | Autenticado | Ninguno (extraído del token) | Objeto `User` completo | `200 OK`<br>`401 Unauthorized` | N/A | N/A | Header y Profile |
| **07** | Listar Coleccionables | `GET` | `/collectibles` (y `/api/v1/collectibles`) | Pública | Cualquiera | Query param opcional: `?category=string` | `Collectible[]` | `200 OK` | Filtrado opcional por categoría | `category` sanitizado | `collectiblesApi.getCollectibles()` (`marketplace/page.tsx`) |
| **08** | Detalle de Coleccionable | `GET` | `/collectibles/{id}` (y `/api/v1/collectibles/{id}`) | Pública | Cualquiera | Path param: `id` (Long) | `Collectible` (con `rating`, `reviewCount`, `media`, `completeness`, etc.) | `200 OK`<br>`404 Not Found` | N/A | `@Positive id` | `collectiblesApi.getCollectibleById()` (`marketplace/[id]/page.tsx`) |
| **09** | Crear Coleccionable | `POST` | `/collectibles` (y `/api/v1/collectibles`) | Bearer Token | USER | `{"communityId": 1, "name": "string", "description": "string", "userId": 1, "value": 100.0, "category": "string", "eraYear": 1998, "primaryImageUrl": "string"}` | Objeto `Collectible` creado | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank name`<br>`@NotBlank description`<br>`@Positive value`<br>`communityId` opcional | `collectiblesApi.createCollectible()` (`collectibles/new/page.tsx`) |
| **10** | Obtener Galería Multimedia | `GET` | `/media` (y `/api/v1/media`) | Pública | Cualquiera | Query: `?ElementId=1&ElementType=collectible` | `Media[]` | `200 OK` | Filtrado por elemento | `@NotNull ElementId`<br>`@NotBlank ElementType` | `collectiblesApi.getCollectibleMedia()` |
| **11** | Subir Multimedia | `POST` | `/upload-media` (y `/api/v1/media/upload`) | Bearer Token | USER | `{"mediaName": "string", "content": "base64", "contentType": "image/jpeg", "attachedToId": 1, "attachedToType": "collectible"}` | `{"id": 1, "mediaURL": "string"}` | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank mediaName`<br>`@NotBlank content`<br>`@NotBlank contentType`<br>`@NotNull attachedToId` | `collectiblesApi.uploadMedia()` |
| **12** | Listar Subastas | `GET` | `/auctions` (y `/api/v1/auctions`) | Pública | Cualquiera | Ninguno | `Auction[]` | `200 OK` | Lista de subastas abiertas | N/A | `auctionsApi.getAuctions()` (`auctions/page.tsx`, `profile/page.tsx`) |
| **13** | Detalle de Subasta | `GET` | `/auctions/{id}` (y `/api/v1/auctions/{id}`) | Pública | Cualquiera | Path param: `id` (Long) | Objeto `Auction` con lista de `bids` ordenadas descendente | `200 OK`<br>`404 Not Found` | N/A | `@Positive id` | `auctionsApi.getAuctionById()` (`auctions/[id]/page.tsx`) |
| **14** | Crear Subasta | `POST` | `/auctions` (y `/api/v1/auctions`) | Bearer Token | USER (Dueño) | `{"communityId": 1, "auctioneerId": 1, "collectibleId": 1, "startingPrice": 500, "deadline": "ISO-date"}` | Objeto `Auction` creado | `201 Created`<br>`400 Bad Request`<br>`403 Forbidden` (si no es dueño)<br>`409 Conflict` (si ya está en proceso) | N/A | `@NotNull collectibleId`<br>`@Positive startingPrice`<br>`@Future deadline` | `auctionsApi.createAuction()` (`product-detail-view.tsx`) |
| **15** | Registrar Puja (Bid) | `POST` | `/auctions/bids` (y `/api/v1/auctions/{id}/bids`) | Bearer Token | USER | `{"auctionId": 1, "amount": 600.0, "userId": 1}` | Objeto `Bid` registrado | `201 Created`<br>`400 Bad Request` (oferta insuficiente o subasta cerrada)<br>`401 Unauthorized`<br>`404 Not Found` | N/A | `@NotNull auctionId`<br>`@Positive amount` | `auctionsApi.postBid()` (`auction-detail-view.tsx`) |
| **16** | Listar Comunidades | `GET` | `/communities` (y `/api/v1/communities`) | Pública | Cualquiera | Ninguno | `Community[]` | `200 OK` | Catálogo de gremios | N/A | `communitiesApi.getCommunities()` (`communities/page.tsx`) |
| **17** | Comunidades de Usuario | `GET` | `/communities/{userId}` (y `/api/v1/users/{userId}/communities`) | Bearer Token | Cualquiera | Path param: `userId` (Long) | `Community[]` | `200 OK` | Filtrado por membresía | `@Positive userId` | `communitiesApi.getUserCommunities()` |
| **18** | Buscar Comunidades | `GET` | `/search/communities` (y `/api/v1/communities/search`) | Pública | Cualquiera | Query param: `?SearchTerm=string` | `Community[]` | `200 OK` | Búsqueda por término | `@NotBlank SearchTerm` | `communitiesApi.searchCommunities()` |
| **19** | Fundar Comunidad | `POST` | `/new-community` (y `/api/v1/communities`) | Bearer Token | USER | `{"name": "string", "description": "string", "userId": 1, "imageUrl": "string"}` | `{"id": 1, "name": "string", ...}` | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank name`<br>`@NotBlank description` | `communitiesApi.createCommunity()` (`communities/new/page.tsx`) |
| **20** | Unirse a Comunidad | `POST` | `/join-community` (y `/api/v1/communities/{id}/join`) | Bearer Token | USER | `{"communityId": 1, "userId": 1}` | `{}` | `200 OK`<br>`400 Bad Request`<br>`401 Unauthorized`<br>`404 Not Found` | N/A | `@NotNull communityId` | `communitiesApi.joinCommunity()` (`community-wall-view.tsx`) |
| **21** | Feed de Comunidad | `GET` | `/{communityId}/feed` (y `/api/v1/communities/{id}/feed`) | Pública | Cualquiera | Path param: `communityId` (Long) | `FeedItem[]` | `200 OK`<br>`404 Not Found` | Feed unificado de publicaciones, coleccionables y subastas | `@Positive communityId` | `communitiesApi.getCommunityFeed()` (`communities/[id]/page.tsx`) |
| **22** | Buscar en Feed | `GET` | `/community/{communityId}/search` (y `/api/v1/communities/{id}/feed/search`) | Pública | Cualquiera | Path param: `communityId`, Query: `?query=string` | `FeedItem[]` | `200 OK` | Búsqueda en el muro | `@NotBlank query` | `communitiesApi.searchInCommunity()` |
| **23** | Crear Publicación (Post) | `POST` | `/new-post` (y `/api/v1/posts`) | Bearer Token | USER | `{"title": "string", "content": "string", "communityId": 1, "authorId": 1}` | Objeto `Post` creado | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank title`<br>`@NotBlank content`<br>`@NotNull communityId` | `postsApi.createPost()` (`community-wall-view.tsx`) |
| **24** | Detalle de Publicación | `GET` | `/posts/{id}` (y `/api/v1/posts/{id}`) | Pública | Cualquiera | Path param: `id` (Long) | Objeto `Post` | `200 OK`<br>`404 Not Found` | N/A | `@Positive id` | `postsApi.getPostById()` (`posts/[id]/page.tsx`) |
| **25** | Comentarios de Coleccionable | `GET` | `/collectible/{id}/comments` (y `/api/v1/collectibles/{id}/comments`) | Pública | Cualquiera | Path param: `id` (Long) | `Comment[]` | `200 OK` | N/A | `@Positive id` | `commentsApi.getCollectibleComments()` (`marketplace/[id]`) |
| **26** | Comentar Coleccionable | `POST` | `/collectible/{id}/comments` (y `/api/v1/collectibles/{id}/comments`) | Bearer Token | USER | Path param: `id`, Body: `{"authorId": 1, "content": "string"}` | Objeto `Comment` creado | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank content` | `commentsApi.postCollectibleComment()` (`product-detail-view`) |
| **27** | Comentarios de Post | `GET` | `/post/{id}/comments` (y `/api/v1/posts/{id}/comments`) | Pública | Cualquiera | Path param: `id` (Long) | `Comment[]` | `200 OK` | N/A | `@Positive id` | `commentsApi.getPostComments()` (`posts/[id]`) |
| **28** | Comentar en Post | `POST` | `/post/{id}/comment` (y `/api/v1/posts/{id}/comments`) | Bearer Token | USER | Path param: `id`, Body: `{"authorId": 1, "content": "string"}` | Objeto `Comment` creado | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotBlank content` | `commentsApi.postPostComment()` (`post-detail-view`) |
| **29** | Reseñas de Coleccionable | `GET` | `/collectible/{id}/reviews` (y `/api/v1/collectibles/{id}/reviews`) | Pública | Cualquiera | Path param: `id` (Long) | `Review[]` | `200 OK` | N/A | `@Positive id` | `commentsApi.getReviewsForCollectible()` (`marketplace/[id]`) |
| **30** | Publicar Reseña | `POST` | `/collectible/new-review` (y `/api/v1/collectibles/{id}/reviews`) | Bearer Token | USER | `{"reviewerId": 1, "collectibleId": 1, "content": "string", "rating": 5}` | Objeto `Review` creado | `201 Created`<br>`400 Bad Request`<br>`401 Unauthorized` | N/A | `@NotNull collectibleId`<br>`@Min(1) @Max(5) rating`<br>`@NotBlank content` | `commentsApi.postReview()` (`product-detail-view`) |

---

## 3. Manejo de Errores: Especificación RFC 9457 (ProblemDetail)

Para todos los errores HTTP (400, 401, 403, 404, 409, 422, 500), el backend emitirá el formato estándar RFC 9457:

```json
{
  "type": "https://collectioneer.art/errors/outbid-error",
  "title": "Invalid Bid Amount",
  "status": 400,
  "detail": "La oferta debe ser estrictamente mayor a S/ 780.00",
  "instance": "/auctions/bids",
  "errorCode": "AUCTION_BID_TOO_LOW",
  "timestamp": "2026-09-25T16:30:00Z",
  "validationErrors": [
    {
      "field": "amount",
      "message": "Debe superar la puja actual de S/ 780.00"
    }
  ]
}
```
El cliente `apiClient` del frontend lee `res.text()` o `res.statusText` en `!res.ok` y lanza `Error(errorText)`. Al serializar `detail` y el cuerpo JSON, el frontend muestra de forma transparente los mensajes de error humanos al usuario.
