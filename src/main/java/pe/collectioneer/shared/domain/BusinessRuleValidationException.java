package pe.collectioneer.shared.domain;

public class BusinessRuleValidationException extends DomainException {

    public BusinessRuleValidationException(String message, String errorCode) {
        super(message, errorCode);
    }

    public BusinessRuleValidationException(String message) {
        super(message, "BUSINESS_RULE_VIOLATION");
    }
}
