package pe.collectioneer.community.application.dto;

import pe.collectioneer.community.domain.model.Community;

public record CommunityResponse(
        Long id,
        String name,
        String description,
        String imageUrl,
        Integer memberCount,
        Integer postCount,
        Boolean isJoined
) {
    public static CommunityResponse fromDomain(Community community, boolean isJoined) {
        return new CommunityResponse(
                community.getId(),
                community.getName(),
                community.getDescription(),
                community.getImageUrl(),
                community.getMemberCount(),
                community.getPostCount(),
                isJoined
        );
    }
}
