package pe.collectioneer.shared.domain;

public class ResourceConflictException extends DomainException {

    public ResourceConflictException(String message) {
        super(message, "RESOURCE_CONFLICT");
    }

    public ResourceConflictException(String message, String errorCode) {
        super(message, errorCode);
    }
}
