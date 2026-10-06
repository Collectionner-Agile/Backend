package pe.collectioneer.community.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "community_members")
@IdClass(CommunityMemberId.class)
public class CommunityMemberJpaEntity {

    @Id
    @Column(name = "community_id", nullable = false)
    private Long communityId;

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    public CommunityMemberJpaEntity() {
    }

    public CommunityMemberJpaEntity(Long communityId, Long userId, Instant joinedAt) {
        this.communityId = communityId;
        this.userId = userId;
        this.joinedAt = joinedAt != null ? joinedAt : Instant.now();
    }

    public Long getCommunityId() { return communityId; }
    public void setCommunityId(Long communityId) { this.communityId = communityId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Instant getJoinedAt() { return joinedAt; }
    public void setJoinedAt(Instant joinedAt) { this.joinedAt = joinedAt; }
}
