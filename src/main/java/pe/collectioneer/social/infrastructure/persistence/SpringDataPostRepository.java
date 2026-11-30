package pe.collectioneer.social.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SpringDataPostRepository extends JpaRepository<PostJpaEntity, Long> {

    List<PostJpaEntity> findByCommunityIdOrderByCreatedAtDesc(Long communityId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE PostJpaEntity p SET p.commentsCount = p.commentsCount + :delta "
            + "WHERE p.id = :id AND p.commentsCount + :delta >= 0")
    void addToCommentCount(@Param("id") Long id, @Param("delta") int delta);

    @Query("SELECT p FROM PostJpaEntity p WHERE LOWER(p.title) LIKE LOWER(CONCAT('%', :term, '%')) OR LOWER(p.content) LIKE LOWER(CONCAT('%', :term, '%')) ORDER BY p.createdAt DESC")
    List<PostJpaEntity> searchByTerm(@Param("term") String term);
}
