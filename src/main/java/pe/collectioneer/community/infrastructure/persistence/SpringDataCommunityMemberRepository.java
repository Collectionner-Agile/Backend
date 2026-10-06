package pe.collectioneer.community.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SpringDataCommunityMemberRepository extends JpaRepository<CommunityMemberJpaEntity, CommunityMemberId> {
    List<CommunityMemberJpaEntity> findByCommunityId(Long communityId);
    boolean existsByCommunityIdAndUserId(Long communityId, Long userId);
    void deleteByCommunityIdAndUserId(Long communityId, Long userId);
    void deleteByCommunityId(Long communityId);
}
