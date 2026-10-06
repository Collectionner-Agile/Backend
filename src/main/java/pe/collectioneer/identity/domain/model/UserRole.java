package pe.collectioneer.identity.domain.model;

public enum UserRole {
    ROLE_USER,
    ROLE_ADMIN;

    public static UserRole fromString(String role) {
        if (role == null) return ROLE_USER;
        try {
            return UserRole.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ROLE_USER;
        }
    }
}
