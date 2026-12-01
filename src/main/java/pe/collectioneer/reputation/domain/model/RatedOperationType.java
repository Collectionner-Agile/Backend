package pe.collectioneer.reputation.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.util.Arrays;

/** The operations that allow a rating: a completed sale or an accepted exchange (HU09). */
public enum RatedOperationType {
    SALE,
    EXCHANGE;

    /** "sale" or "exchange": how clients see it. */
    public String apiName() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static RatedOperationType fromApiName(String name) {
        return Arrays.stream(values()).filter(type -> type.apiName().equals(name)).findFirst()
                .orElseThrow(() -> new BusinessRuleValidationException(
                        "operationType debe ser sale o exchange.", "INVALID_OPERATION_TYPE"));
    }
}
