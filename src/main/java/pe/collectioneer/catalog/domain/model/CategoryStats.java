package pe.collectioneer.catalog.domain.model;

import java.math.BigDecimal;

/** How many pieces a category has and their estimated value; categoryId null = not in the taxonomy. */
public record CategoryStats(Long categoryId, long pieces, BigDecimal value) {
}
