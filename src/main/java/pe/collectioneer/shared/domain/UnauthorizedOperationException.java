package pe.collectioneer.shared.domain;

public class UnauthorizedOperationException extends DomainException {

    public UnauthorizedOperationException(String message) {
        super(message, "ACCESS_DENIED");
    }

    public UnauthorizedOperationException(String message, String errorCode) {
        super(message, errorCode);
    }
}
