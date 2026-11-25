package pe.collectioneer.catalog.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "media_assets")
public class MediaAssetJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "collectible_id")
    private Long collectibleId;

    @Column(name = "uploader_id", nullable = false)
    private Long uploaderId;

    @Column(name = "media_name", nullable = false)
    private String mediaName;

    @Column(name = "media_url", nullable = false, columnDefinition = "TEXT")
    private String mediaUrl;

    @Column(name = "content_type", length = 100)
    private String contentType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "storage_key", length = 300)
    private String storageKey;

    public MediaAssetJpaEntity() {
    }

    public MediaAssetJpaEntity(Long id, Long collectibleId, Long uploaderId, String mediaName, String mediaUrl, String contentType, Instant createdAt) {
        this.id = id;
        this.collectibleId = collectibleId;
        this.uploaderId = uploaderId;
        this.mediaName = mediaName;
        this.mediaUrl = mediaUrl;
        this.contentType = contentType;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public void setCollectibleId(Long collectibleId) { this.collectibleId = collectibleId; }
    public Long getUploaderId() { return uploaderId; }
    public void setUploaderId(Long uploaderId) { this.uploaderId = uploaderId; }
    public String getMediaName() { return mediaName; }
    public void setMediaName(String mediaName) { this.mediaName = mediaName; }
    public String getMediaUrl() { return mediaUrl; }
    public void setMediaUrl(String mediaUrl) { this.mediaUrl = mediaUrl; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getStorageKey() { return storageKey; }
    public void setStorageKey(String storageKey) { this.storageKey = storageKey; }
}
