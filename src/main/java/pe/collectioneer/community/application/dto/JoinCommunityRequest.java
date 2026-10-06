package pe.collectioneer.community.application.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

public record JoinCommunityRequest(
        @JsonAlias({"communityId", "id"})
        Object communityId, // Handles both Long and String as sent by frontend ("1" or 1)

        Long userId
) {
    public Long getParsedCommunityId() {
        if (communityId instanceof Number number) {
            return number.longValue();
        }
        if (communityId instanceof String str) {
            return Long.parseLong(str.trim());
        }
        return null;
    }
}
