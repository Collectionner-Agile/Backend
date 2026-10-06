package pe.collectioneer.identity.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface SpringDataExternalIdentityRepository extends JpaRepository<ExternalIdentityJpaEntity, Long> {
    Optional<ExternalIdentityJpaEntity> findByProviderAndProviderSubject(String provider, String providerSubject);
}
