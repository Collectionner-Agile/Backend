package pe.collectioneer.identity.application.dto;

public record RegisterUserResponse(
        String token,
        UserDto user
) {
    public record UserDto(
            Long id,
            String username,
            String email,
            String name
    ) {}
}
