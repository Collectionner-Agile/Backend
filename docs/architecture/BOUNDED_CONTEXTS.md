# Bounded Contexts Specification — Collectioneer

**Arquitecto / Rol:** Agent 03 — Domain-Driven Design Architect  
**Paradigma:** Modular Monolith + Domain-Driven Design (DDD)  
**Objetivo:** Delimitar fronteras explícitas del modelo conceptual evitando acoplamientos espurios y dependencias circulares.

```mermaid
flowchart TD
    subgraph IdentityContext ["1. Identity & Access Context"]
        UserAccount["UserAccount (Aggregate Root)"]
        ResetTokenVO["PasswordResetToken (Value Object)"]
    end

    subgraph CatalogContext ["2. Catalog & Collectibles Context"]
        CollectibleItem["CollectibleItem (Aggregate Root)"]
        MediaAsset["MediaAsset (Entity)"]
        RatingStats["RatingStats (Value Object)"]
    end

    subgraph AuctionContext ["3. Auction & Bidding Context"]
        Auction["Auction (Aggregate Root)"]
        Bid["Bid (Entity)"]
    end

    subgraph CommunityContext ["4. Community & Guilds Context"]
        Community["Community (Aggregate Root)"]
        Membership["CommunityMember (Entity)"]
    end

    subgraph SocialContext ["5. Social & Engagement Context"]
        Post["Post (Aggregate Root)"]
        Comment["Comment (Entity)"]
        Review["Review (Entity)"]
    end

    %% Context Relationships
    IdentityContext -->|userId| CatalogContext
    IdentityContext -->|auctioneerId / bidderId| AuctionContext
    IdentityContext -->|authorId / reviewerId| SocialContext
    IdentityContext -->|memberId| CommunityContext

    CatalogContext -->|collectibleId| AuctionContext
    CatalogContext -->|collectibleId| SocialContext

    CommunityContext -->|communityId| CatalogContext
    CommunityContext -->|communityId| AuctionContext
    CommunityContext -->|communityId| SocialContext
```

---

## 1. Definición de Bounded Contexts

### Context 1: `identity` (Identidad, Credenciales y Perfil)
- **Propósito:** Registro, autenticación, autorización mediante roles (ROLE_USER, ROLE_ADMIN), gestión de tokens JWT y recuperación de contraseñas de un solo uso.
- **Entrada (Inbound Ports):** Login, Registro, Solicitud de Recuperación, Restablecimiento con Token, Consulta de Perfil.
- **Salida (Outbound Ports):** `UserAccountRepository`, `PasswordEncoderPort`, `TokenProviderPort`, `EmailNotificationPort`.

### Context 2: `catalog` (Custodia y Coleccionables)
- **Propósito:** Gestión del inventario de piezas históricas, piezas de arte y memorabilia de los coleccionistas. Control del estado de la pieza (`isLinkedToProcess`), metadatos técnicos (categoría, año/era, completitud, condición) y galería de fotos asociadas.
- **Invariantes Clave:**
  - Una pieza no puede vincularse a una nueva subasta si ya tiene `isLinkedToProcess == true`.
  - El valor o precio estimado de la pieza debe ser mayor o igual a cero.
  - La calificación (`rating`) y el total de reseñas (`reviewCount`) se actualizan transaccionalmente al registrar reseñas en el contexto social.

### Context 3: `auction` (Subastas y Pujas en Tiempo Real)
- **Propósito:** Orquestación de subastas con plazo de caducidad (`deadline`), fijación de precio de salida (`startingPrice`) y registro transaccional concurrente de posturas de compra (`Bid`).
- **Invariantes Clave:**
  - Ninguna puja puede registrarse si la subasta está cerrada (`isOpen == false`) o si el reloj del sistema ha superado el `deadline`.
  - El monto ofertado (`amount`) debe superar estrictamente a la puja más alta actual (`currentHighestBid`), o al precio inicial (`startingPrice`) si es la primera puja.
  - El subastador (`auctioneerId`) no puede pujar en su propia subasta.
  - Las pujas son inmutables y quedan ordenadas cronológicamente con marca de tiempo oficial del servidor.

### Context 4: `community` (Comunidades y Muros)
- **Propósito:** Creación y descubrimiento de gremios temáticos (ej. "Retro Gaming", "Lego Collectors", "TCG Grail Keepers"), conteo de miembros y membresía activa.
- **Invariantes Clave:**
  - El nombre de la comunidad no puede estar vacío y debe ser único.
  - Un usuario no puede unirse duplicadamente a una misma comunidad.

### Context 5: `social` (Discusión, Publicaciones y Valoraciones)
- **Propósito:** Publicaciones textuales enriquecidas en Markdown (`Post`), comentarios en hilos (`Comment`) tanto para posts como para coleccionables, y reseñas con calificación de 1 a 5 estrellas (`Review`).
- **Invariantes Clave:**
  - Las calificaciones de reseñas están estrictamente acotadas entre 1 y 5 estrellas.
  - Ni los debates ni los comentarios pueden contener cuerpos en blanco.

---

## 2. Mapa de Contextos y Estrategia de Comunicación

1. **Monolito Modular:** Cada contexto se aísla en su propio paquete Java (`collectioneer.identity`, `collectioneer.catalog`, `collectioneer.auction`, `collectioneer.community`, `collectioneer.social`).
2. **Desacoplamiento mediante IDs Primitivos:** Los contextos no comparten entidades JPA directamente (no existen `@ManyToOne` entre Bounded Contexts diferentes). Se comunican mediante identificadores numéricos (`userId`, `collectibleId`, `communityId`) o mediante Application Services y Domain Events.
3. **Consistencia Transaccional:**
   - La creación de una subasta actualiza el estado `isLinkedToProcess = true` y `auctionId = auction.getId()` del coleccionable en el mismo boundary de aplicación.
   - El registro de una reseña desencadena el recálculo atómico de `rating` y `reviewCount` en el coleccionable correspondiente.
