package pe.collectioneer.catalog.domain.model;

import java.time.Instant;

public class MediaAsset {

    private Long id;
    private Long collectibleId;
    private Long uploaderId;
    private String mediaName;
    private String mediaUrl;
    private String contentType;
    private Instant createdAt;
    /** Object key in media storage (V15); null for inline data: URIs. */
    private String storageKey;

    public MediaAsset(Long id, Long collectibleId, Long uploaderId, String mediaName, String mediaUrl, String contentType,
                      Instant createdAt, String storageKey) {
        this(id, collectibleId, uploaderId, mediaName, mediaUrl, contentType, createdAt);
        this.storageKey = storageKey;
    }

    public MediaAsset(Long id, Long collectibleId, Long uploaderId, String mediaName, String mediaUrl, String contentType, Instant createdAt) {
        this.id = id;
        this.collectibleId = collectibleId;
        this.uploaderId = uploaderId;
        this.mediaName = mediaName;
        this.mediaUrl = mediaUrl;
        this.contentType = contentType;
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static MediaAsset create(Long collectibleId, Long uploaderId, String mediaName, String mediaUrl, String contentType) {
        return new MediaAsset(null, collectibleId, uploaderId, mediaName, mediaUrl, contentType, Instant.now());
    }

    public static MediaAsset create(Long collectibleId, Long uploaderId, String mediaName, String mediaUrl, String contentType,
                                    String storageKey) {
        return new MediaAsset(null, collectibleId, uploaderId, mediaName, mediaUrl, contentType, Instant.now(), storageKey);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getCollectibleId() { return collectibleId; }
    public Long getUploaderId() { return uploaderId; }
    public String getMediaName() { return mediaName; }
    public String getMediaUrl() { return mediaUrl; }
    public String getContentType() { return contentType; }
    public Instant getCreatedAt() { return createdAt; }
    public String getStorageKey() { return storageKey; }
}
