package pe.collectioneer.catalog.domain.model;

import pe.collectioneer.shared.domain.ConditionGrade;

import java.time.Instant;

/** The AI condition score a piece was published with (HU11). */
public record AiCondition(ConditionGrade grade, Instant assessedAt) {
}
