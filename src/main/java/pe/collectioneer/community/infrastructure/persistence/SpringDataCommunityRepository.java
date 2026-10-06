package pe.collectioneer.community.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SpringDataCommunityRepository extends JpaRepository<CommunityJpaEntity, Long> {

    Optional<CommunityJpaEntity> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    @Query("SELECT c FROM CommunityJpaEntity c WHERE LOWER(c.name) LIKE LOWER(CONCAT('%', :term, '%')) OR LOWER(c.description) LIKE LOWER(CONCAT('%', :term, '%'))")
    List<CommunityJpaEntity> searchByTerm(@Param("term") String term);

    @Query("SELECT c FROM CommunityJpaEntity c JOIN CommunityMemberJpaEntity m ON c.id = m.communityId WHERE m.userId = :userId")
    List<CommunityJpaEntity> findByUserId(@Param("userId") Long userId);
}
