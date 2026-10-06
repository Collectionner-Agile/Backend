package pe.collectioneer.identity.application.dto;

import pe.collectioneer.identity.domain.model.UserAccount;

public record UserResponse(
        Long id,
        String username,
        String email,
        String name,
        String avatarUrl,
        String bio,
        String location,
        String memberSince,
        boolean hasLocalPassword
) {
    public static UserResponse fromDomain(UserAccount account) {
        return new UserResponse(
                account.getId(),
                account.getUsername(),
                account.getEmail(),
                account.getName(),
                account.getAvatarUrl(),
                account.getBio(),
                account.getLocation(),
                account.getMemberSince() != null ? account.getMemberSince().toString() : null,
                account.getPasswordHash() != null && !account.getPasswordHash().isBlank()
        );
    }
}
