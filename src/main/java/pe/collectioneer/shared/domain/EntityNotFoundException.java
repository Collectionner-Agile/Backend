package pe.collectioneer.shared.domain;

public class EntityNotFoundException extends DomainException {

    public EntityNotFoundException(String entityName, Object id) {
        super(entityName + " no encontrado con identificador: " + id, "RESOURCE_NOT_FOUND");
    }

    public EntityNotFoundException(String message) {
        super(message, "RESOURCE_NOT_FOUND");
    }
}
