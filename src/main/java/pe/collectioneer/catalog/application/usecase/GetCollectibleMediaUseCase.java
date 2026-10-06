package pe.collectioneer.catalog.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.catalog.application.dto.MediaAssetResponse;
import pe.collectioneer.catalog.domain.repository.MediaAssetRepositoryPort;

import java.util.List;

@Service
public class GetCollectibleMediaUseCase {

    private final MediaAssetRepositoryPort mediaRepository;

    public GetCollectibleMediaUseCase(MediaAssetRepositoryPort mediaRepository) {
        this.mediaRepository = mediaRepository;
    }

    @Transactional(readOnly = true)
    public List<MediaAssetResponse> execute(Long collectibleId) {
        return mediaRepository.findByCollectibleId(collectibleId).stream()
                .map(MediaAssetResponse::fromDomain)
                .toList();
    }
}
