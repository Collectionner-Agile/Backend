package pe.collectioneer.identity.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "external_identities", uniqueConstraints = {
        @UniqueConstraint(name = "uk_external_identity_subject", columnNames = {"provider", "provider_subject"}),
        @UniqueConstraint(name = "uk_external_identity_user_provider", columnNames = {"user_id", "provider"})
})
public class ExternalIdentityJpaEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "user_id", nullable = false)
    private Long userId;
    @Column(nullable = false, length = 20)
    private String provider;
    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ExternalIdentityJpaEntity() {}

    public ExternalIdentityJpaEntity(Long userId, String provider, String providerSubject) {
        this.userId = userId;
        this.provider = provider;
        this.providerSubject = providerSubject;
        this.createdAt = Instant.now();
    }

    public Long getUserId() { return userId; }
}
