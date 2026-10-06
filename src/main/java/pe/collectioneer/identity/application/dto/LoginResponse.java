package pe.collectioneer.identity.application.dto;

public record LoginResponse(
        String token,
        Long userId,
        String username,
        String email,
        String name
) {}
