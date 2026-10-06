package pe.collectioneer.shared.domain;

public class ResourceConflictException extends DomainException {

    public ResourceConflictException(String message) {
        super(message, "RESOURCE_CONFLICT");
    }
}
