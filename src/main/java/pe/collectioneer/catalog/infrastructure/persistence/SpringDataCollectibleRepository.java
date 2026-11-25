package pe.collectioneer.catalog.infrastructure.persistence;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SpringDataCollectibleRepository extends JpaRepository<CollectibleJpaEntity, Long> {

    List<CollectibleJpaEntity> findByCategoryIgnoreCase(String category);

    List<CollectibleJpaEntity> findByOwnerId(Long ownerId);

    List<CollectibleJpaEntity> findByCommunityId(Long communityId);

    @Query("SELECT DISTINCT c.category FROM CollectibleJpaEntity c WHERE c.category IS NOT NULL")
    List<String> findDistinctCategories();

    List<CollectibleJpaEntity> findBySearchTextIsNull(Pageable page);

    @Query("SELECT DISTINCT c.category FROM CollectibleJpaEntity c WHERE c.categoryId IS NULL AND c.category IS NOT NULL")
    List<String> findUnmappedCategories();

    @Modifying
    @Query("UPDATE CollectibleJpaEntity c SET c.categoryId = :categoryId WHERE c.categoryId IS NULL AND c.category = :category")
    int assignCategory(@Param("category") String category, @Param("categoryId") Long categoryId);

    /** [collectibleId, slug] for pieces whose category is in the taxonomy. */
    @Query("SELECT c.id, cat.slug FROM CollectibleJpaEntity c JOIN CategoryJpaEntity cat ON cat.id = c.categoryId WHERE c.id IN :ids")
    List<Object[]> findCategorySlugs(@Param("ids") java.util.Collection<Long> ids);

    @Query("SELECT c FROM CollectibleJpaEntity c WHERE LOWER(c.name) LIKE LOWER(CONCAT('%', :query, '%')) OR LOWER(c.description) LIKE LOWER(CONCAT('%', :query, '%'))")
    List<CollectibleJpaEntity> searchByNameOrDescription(@Param("query") String query);
}
