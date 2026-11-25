package pe.collectioneer.shared.domain;

/** Uploaded content whose real type or size is not accepted (maps to 413/415). */
public class UnsupportedContentException extends DomainException {

    private final boolean tooLarge;

    public UnsupportedContentException(String message, String errorCode, boolean tooLarge) {
        super(message, errorCode);
        this.tooLarge = tooLarge;
    }

    public boolean isTooLarge() {
        return tooLarge;
    }
}
