package pe.collectioneer.shared.domain;

public class ServiceUnavailableException extends DomainException {

    public ServiceUnavailableException(String message, String errorCode) {
        super(message, errorCode);
    }
}
