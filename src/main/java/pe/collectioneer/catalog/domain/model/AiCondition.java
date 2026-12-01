package pe.collectioneer.catalog.domain.model;

import pe.collectioneer.shared.domain.ConditionGrade;
import pe.collectioneer.shared.domain.PriceEstimate;

import java.time.Instant;

/** The AI condition score a piece was published with (HU11), and its reference price if there was one. */
public record AiCondition(ConditionGrade grade, Instant assessedAt, PriceEstimate price) {
}
