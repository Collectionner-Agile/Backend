package pe.collectioneer.identity.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.time.Instant;

public interface SpringDataOAuthLoginTicketRepository extends JpaRepository<OAuthLoginTicketJpaEntity, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from OAuthLoginTicketJpaEntity t where t.tokenHash = :hash")
    Optional<OAuthLoginTicketJpaEntity> findForExchange(@Param("hash") String hash);

    @Modifying
    @Query("delete from OAuthLoginTicketJpaEntity t where t.expiresAt < :cutoff")
    int deleteExpired(@Param("cutoff") Instant cutoff);
}
