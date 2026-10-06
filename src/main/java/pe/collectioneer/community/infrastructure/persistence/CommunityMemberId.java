package pe.collectioneer.community.infrastructure.persistence;

import java.io.Serializable;
import java.util.Objects;

public class CommunityMemberId implements Serializable {

    private Long communityId;
    private Long userId;

    public CommunityMemberId() {
    }

    public CommunityMemberId(Long communityId, Long userId) {
        this.communityId = communityId;
        this.userId = userId;
    }

    public Long getCommunityId() { return communityId; }
    public void setCommunityId(Long communityId) { this.communityId = communityId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CommunityMemberId that = (CommunityMemberId) o;
        return Objects.equals(communityId, that.communityId) && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(communityId, userId);
    }
}
