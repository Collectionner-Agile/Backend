# Domain Model Specification — Collectioneer

**Arquitecto / Rol:** Agent 03 — Domain-Driven Design Architect  
**Paradigma:** Domain-Driven Design (DDD) Táctico  
**Objetivo:** Modelar los Agregados, Entidades, Objetos de Valor (Value Objects), Invariantes y Servicios de Dominio reales del sistema.

---

## 1. Agregados y Raíces de Agregado (Aggregate Roots)

### 1. Agregado: `UserAccount` (Context: `identity`)
- **Tipo:** Aggregate Root
- **Identificador:** `Long id`
- **Atributos:**
  - `Username username` (Value Object: 3-30 caracteres, alfanumérico con guión bajo)
  - `Email email` (Value Object: formato RFC 5322 válido)
  - `PasswordHash passwordHash` (Value Object: hash seguro BCrypt o Argon2)
  - `String fullName`
  - `String avatarUrl`
  - `String bio`
  - `String location`
  - `UserRole role` (ROLE_USER, ROLE_ADMIN)
  - `Instant memberSince`
  - `PasswordResetToken resetToken` (Value Object nullable: hash del token, expirationInstant, used)
- **Comportamiento e Invariantes:**
  - `changePassword(PasswordHash newPassword)`: Actualiza la credencial y revoca cualquier token de recuperación activo.
  - `requestPasswordReset(Duration validity)`: Genera un token aleatorio criptográficamente seguro, guarda su hash SHA-256 y marca la expiración (ej. 15 minutos).
  - `completePasswordReset(String rawToken, PasswordHash newPassword)`: Verifica que el token no haya expirado, no haya sido usado y coincida con el hash; si es válido, actualiza la contraseña e invalida el token.

---

### 2. Agregado: `CollectibleItem` (Context: `catalog`)
- **Tipo:** Aggregate Root
- **Identificador:** `Long id`
- **Atributos:**
  - `String name`
  - `Long ownerId` (Referencia al usuario custodio)
  - `Long communityId` (Referencia al gremio)
  - `BigDecimal value` (Valor de tasación / precio)
  - `String description`
  - `boolean isLinkedToProcess` (Flag de compromiso en subasta/venta)
  - `Long activeAuctionId` (Nullable)
  - `RatingStats ratingStats` (Value Object: `double averageRating`, `int totalReviews`)
  - `String category`
  - `Integer eraYear`
  - `Double conditionEstimated` (Puntuación fotogramétrica 1.0 - 10.0)
  - `List<String> completeness` (Lista inmutable de componentes incluidos)
  - `List<MediaAsset> mediaAssets` (Entidades internas del agregado)
  - `Instant createdAt`
  - `Instant updatedAt`
- **Comportamiento e Invariantes:**
  - `linkToAuction(Long auctionId)`: Lanza `IllegalStateException` si `isLinkedToProcess` ya es `true`. Establece `isLinkedToProcess = true` y asigna `activeAuctionId`.
  - `unlinkFromAuction()`: Restablece `isLinkedToProcess = false` y `activeAuctionId = null`.
  - `updateRating(double newAverage, int newCount)`: Invariante: `newAverage` debe estar entre 1.0 y 5.0, y `newCount >= 0`.
  - `addMediaAsset(String name, String url, Long uploaderId)`: Añade un elemento multimedia a la galería.

---

### 3. Agregado: `Auction` (Context: `auction`)
- **Tipo:** Aggregate Root
- **Identificador:** `Long id`
- **Atributos:**
  - `Long communityId`
  - `Long auctioneerId` (Usuario subastador)
  - `Long collectibleId` (Pieza subastada)
  - `BigDecimal startingPrice`
  - `BigDecimal currentHighestBid`
  - `int bidCount`
  - `Instant deadline`
  - `AuctionStatus status` (OPEN, CLOSED, CANCELLED)
  - `List<Bid> bids` (Colección de pujas ordenadas)
  - `Instant createdAt`
  - `Instant updatedAt`
- **Comportamiento e Invariantes:**
  - `placeBid(Long bidderId, BigDecimal amount, Instant now)`:
    - **Invariante 1:** `status` debe ser `OPEN` y `now.isBefore(deadline)`. Si ya pasó el plazo, la subasta pasa automáticamente a `CLOSED` y se rechaza la puja.
    - **Invariante 2:** `bidderId` no puede ser igual a `auctioneerId` (el dueño no puede auto-pujarse).
    - **Invariante 3:** `amount` debe ser estrictamente mayor a `currentHighestBid` (o `>= startingPrice` si `bidCount == 0`).
    - Al aceptar la puja: se añade `new Bid(...)`, se actualiza `currentHighestBid = amount` y `bidCount++`.
  - `closeAuction(Instant now)`: Cierra formalmente la subasta.

---

### 4. Agregado: `Community` (Context: `community`)
- **Tipo:** Aggregate Root
- **Identificador:** `Long id`
- **Atributos:**
  - `String name` (Único en el sistema)
  - `String description`
  - `String imageUrl`
  - `int memberCount`
  - `int postCount`
  - `Set<Long> memberIds` (Colección de IDs de miembros)
  - `Instant createdAt`
- **Comportamiento e Invariantes:**
  - `join(Long userId)`: Si el usuario ya es miembro, es idempotente o lanza advertencia; si es nuevo, lo añade a `memberIds` e incrementa `memberCount`.
  - `incrementPostCount()`: Incrementa el contador de debates de la comunidad.

---

### 5. Agregado: `Post` (Context: `social`)
- **Tipo:** Aggregate Root
- **Identificador:** `Long id`
- **Atributos:**
  - `String title`
  - `String content` (Markdown)
  - `Long authorId`
  - `Long communityId`
  - `int likesCount`
  - `int commentsCount`
  - `List<Comment> comments`
  - `Instant createdAt`
  - `Instant updatedAt`
- **Comportamiento e Invariantes:**
  - `addComment(Long authorId, String body, Instant now)`: Invalida cuerpos vacíos. Incrementa `commentsCount`.

---

### 6. Agregado / Entidad Especial: `CollectibleReview` (Context: `social`)
- **Identificador:** `Long id`
- **Atributos:**
  - `Long collectibleId`
  - `Long reviewerId`
  - `String content`
  - `int rating` (Invariante estricto: 1 <= rating <= 5)
  - `Instant createdAt`
  - `Instant updatedAt`

---

## 2. Invariantes Globales de Dominio Resumidos

| Agregado | Invariante | Consecuencia en Violación |
|---|---|---|
| `UserAccount` | Email único y formato válido | `DuplicateEmailException` / `InvalidEmailException` |
| `UserAccount` | Contraseña mínima de 8 caracteres | `WeakPasswordException` |
| `UserAccount` | Token de recuperación expirable de 1 solo uso | `InvalidTokenException` / `ExpiredTokenException` |
| `CollectibleItem` | No se puede iniciar subasta si `isLinkedToProcess == true` | `CollectibleAlreadyInProcessException` |
| `CollectibleItem` | Precio / Valor >= 0.0 | `NegativePriceException` |
| `Auction` | No se puede pujar en subasta cerrada o vencida | `AuctionClosedException` |
| `Auction` | Oferta debe superar estrictamente a la última | `BidAmountTooLowException` |
| `Auction` | El subastador no puede pujar en su propio lote | `AuctioneerSelfBiddingException` |
| `Community` | Nombre de comunidad no nulo y único | `DuplicateCommunityException` |
| `CollectibleReview` | Rating entero entre 1 y 5 | `InvalidRatingException` |
| `Post` / `Comment` | Cuerpos no pueden estar vacíos o en blanco | `BlankContentException` |
