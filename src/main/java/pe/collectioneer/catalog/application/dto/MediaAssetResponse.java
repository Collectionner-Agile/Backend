package pe.collectioneer.catalog.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pe.collectioneer.catalog.domain.model.MediaAsset;

public record MediaAssetResponse(
        Long id,
        Long uploaderId,
        String mediaName,
        @JsonProperty("mediaURL")
        String mediaURL,
        String createdAt
) {
    public static MediaAssetResponse fromDomain(MediaAsset asset) {
        return new MediaAssetResponse(
                asset.getId(),
                asset.getUploaderId(),
                asset.getMediaName(),
                asset.getMediaUrl(),
                asset.getCreatedAt() != null ? asset.getCreatedAt().toString() : null
        );
    }
}
