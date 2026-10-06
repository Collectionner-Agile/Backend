package pe.collectioneer.shared.domain;

public class AuthenticationFailedException extends DomainException {

    public AuthenticationFailedException(String message) {
        super(message, "AUTHENTICATION_FAILED");
    }

    public AuthenticationFailedException() {
        super("Credenciales inválidas.", "AUTHENTICATION_FAILED");
    }
}
