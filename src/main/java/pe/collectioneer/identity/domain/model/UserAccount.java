package pe.collectioneer.identity.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

public class UserAccount {

    private static final String DELETED_EMAIL_DOMAIN = "@eliminada.invalid";
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$");
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]{3,30}$");

    private Long id;
    private String username;
    private String email;
    private String passwordHash;
    private String name;
    private String avatarUrl;
    private String bio;
    private String location;
    private UserRole role;
    private Instant memberSince;
    private Instant createdAt;
    private Instant updatedAt;
    private int sessionVersion;

    public UserAccount(
            Long id,
            String username,
            String email,
            String passwordHash,
            String name,
            String avatarUrl,
            String bio,
            String location,
            UserRole role,
            Instant memberSince,
            Instant createdAt,
            Instant updatedAt,
            int sessionVersion) {

        validateUsername(username);
        validateEmail(email);
        validateName(name);

        this.id = id;
        this.username = username.trim().toLowerCase();
        this.email = email.trim().toLowerCase();
        this.passwordHash = passwordHash;
        this.name = name.trim();
        this.avatarUrl = avatarUrl;
        this.bio = bio;
        this.location = location;
        this.role = role != null ? role : UserRole.ROLE_USER;
        this.memberSince = memberSince != null ? memberSince : Instant.now();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
        this.updatedAt = updatedAt != null ? updatedAt : Instant.now();
        this.sessionVersion = sessionVersion;
    }

    public static UserAccount createNew(String username, String email, String passwordHash, String name) {
        Instant now = Instant.now();
        return new UserAccount(
                null,
                username,
                email,
                passwordHash,
                name,
                "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&w=400&q=80",
                "Custodio en Collectioneer.",
                "Perú",
                UserRole.ROLE_USER,
                now,
                now,
                now,
                0
        );
    }

    public static UserAccount createOAuth(String username, String email, String name, String avatarUrl) {
        Instant now = Instant.now();
        return new UserAccount(null, username, email, null, name, avatarUrl,
                null, null, UserRole.ROLE_USER, now, now, now, 0);
    }

    /** Also ends every session opened before it: see {@link #getSessionVersion()}. */
    public void updatePassword(String newPasswordHash) {
        if (newPasswordHash == null || newPasswordHash.isBlank()) {
            throw new BusinessRuleValidationException("El hash de contraseña no puede estar vacío");
        }
        this.passwordHash = newPasswordHash;
        this.sessionVersion++;
        this.updatedAt = Instant.now();
    }

    /**
     * What is left of a deleted account: an anonymous owner for what it published and for the
     * history other people share. Nothing personal remains, nobody can sign in, every session ends
     * and the old username and email are free again.
     */
    public void anonymize() {
        this.username = "cuenta_eliminada_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        this.email = username + DELETED_EMAIL_DOMAIN;
        this.passwordHash = null;
        this.name = "Cuenta eliminada";
        this.avatarUrl = null;
        this.bio = null;
        this.location = null;
        this.role = UserRole.ROLE_USER;
        this.sessionVersion++;
        this.updatedAt = Instant.now();
    }

    /** True for what is left of an account after {@link #anonymize()}: nobody is behind it. */
    public boolean isDeleted() {
        return passwordHash == null && email.endsWith(DELETED_EMAIL_DOMAIN);
    }

    /** New profile picture address (object storage URL or inline data URI), set by the upload use case. */
    public void changeAvatar(String avatarUrl) {
        this.avatarUrl = avatarUrl;
        this.updatedAt = Instant.now();
    }

    public void updateProfile(String name, String bio, String location, String avatarUrl) {
        validateName(name);
        this.name = name.trim();
        this.bio = bio;
        this.location = location;
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            this.avatarUrl = avatarUrl;
        }
        this.updatedAt = Instant.now();
    }

    private void validateUsername(String username) {
        if (username == null || !USERNAME_PATTERN.matcher(username.trim()).matches()) {
            throw new BusinessRuleValidationException(
                    "El nombre de usuario debe tener entre 3 y 30 caracteres alfanuméricos o guión bajo.",
                    "INVALID_USERNAME"
            );
        }
    }

    private void validateEmail(String email) {
        if (email == null || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new BusinessRuleValidationException(
                    "El correo electrónico no tiene un formato válido.",
                    "INVALID_EMAIL"
            );
        }
    }

    private void validateName(String name) {
        if (name == null || name.trim().length() < 2 || name.trim().length() > 150) {
            throw new BusinessRuleValidationException(
                    "El nombre completo debe tener entre 2 y 150 caracteres.",
                    "INVALID_NAME"
            );
        }
    }

    // Getters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getName() { return name; }
    public String getAvatarUrl() { return avatarUrl; }
    public String getBio() { return bio; }
    public String getLocation() { return location; }
    public UserRole getRole() { return role; }
    public Instant getMemberSince() { return memberSince; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    /** A session token is valid only while it carries the account's current value. */
    public int getSessionVersion() { return sessionVersion; }
}
