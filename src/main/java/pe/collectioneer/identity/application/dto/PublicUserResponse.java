package pe.collectioneer.identity.application.dto;

/** Public profile fields. Contact email remains private to the authenticated account view. */
public record PublicUserResponse(
        Long id,
        String username,
        String name,
        String avatarUrl,
        String bio,
        String location,
        String memberSince
) {
    public static PublicUserResponse from(UserResponse user) {
        return new PublicUserResponse(user.id(), user.username(), user.name(), user.avatarUrl(), user.bio(), user.location(), user.memberSince());
    }
}
