# ADR 0002: Bounded Context Boundaries & Cross-Context Communication

## Context
In a modular monolith, business boundaries must be clearly delineated to prevent domain erosion. If an aggregate root in the `auction` context holds a direct JPA foreign-key object reference (such as `@ManyToOne`) to an entity in the `catalog` context, Hibernate session boundary issues, lazy loading leaks, and tightly coupled cascades can easily destabilize the system.

## Decision
Enforce strict separation between Bounded Contexts:
1. **Context Isolation:** Define five explicit contexts: `identity`, `catalog`, `auction`, `community`, and `social`.
2. **Identifier-Based Referencing:** Cross-boundary references between aggregates must use primitive identifiers (`Long userId`, `Long collectibleId`, `Long communityId`) rather than direct entity navigation.
3. **Internal Layering:** Each context follows clean hexagonal structure:
   - `domain/`: Pure business logic, aggregates, entities, value objects, domain exceptions, and repository ports (no Spring or infrastructure dependencies).
   - `application/`: Use cases, application services, commands, queries, and boundary orchestration with `@Transactional`.
   - `infrastructure/`: Spring Data JPA entities, database adapters, and external client implementations.
   - `interfaces/rest/`: Controllers, boundary validation, request/response DTOs, and HTTP mapping.

## Alternatives Considered
- **Direct JPA Object Relationships across Contexts:** Rejected due to unintended cascade deletes, massive joined queries, and loss of aggregate independence.
- **Microservice RPC / HTTP Internal Calls:** Rejected due to serialization overhead and process boundary penalties inside a monolith.

## Consequences
- **Positive:** True domain encapsulation, zero accidental cascade mutations across boundaries, and the ability to extract any bounded context into an independent microservice in the future if scale warrants it.
- **Negative:** Slightly more explicit application-level lookups when assembling polymorphic views (e.g. assembling the unified community feed).
