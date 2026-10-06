package pe.collectioneer.shared.infrastructure.security;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SpringDataRevokedTokenRepository extends JpaRepository<RevokedTokenJpaEntity, String> {
    boolean existsByTokenHashAndExpiresAtAfter(String tokenHash, Instant now);

    @Modifying
    @Query("delete from RevokedTokenJpaEntity t where t.expiresAt <= :now")
    int deleteExpired(Instant now);
}
