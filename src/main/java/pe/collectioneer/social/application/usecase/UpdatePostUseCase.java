package pe.collectioneer.social.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.application.dto.PostResponse;
import pe.collectioneer.social.application.dto.UpdatePostRequest;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

@Service
public class UpdatePostUseCase {

    private final PostRepositoryPort postRepository;
    private final UserRepositoryPort userRepository;

    public UpdatePostUseCase(
            PostRepositoryPort postRepository,
            UserRepositoryPort userRepository) {
        this.postRepository = postRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public PostResponse execute(Long postId, UpdatePostRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new EntityNotFoundException("Publicación no encontrada con ID: " + postId));

        if (!post.getAuthorId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para modificar esta publicación.");
        }

        post.updateContent(request.title(), request.content());
        Post updated = postRepository.save(post);

        var author = userRepository.findById(post.getAuthorId());
        String authorName = author.map(u -> u.getUsername()).orElse("user_" + post.getAuthorId());
        String authorAvatar = author.map(u -> u.getAvatarUrl()).orElse(null);

        return PostResponse.fromDomain(updated, authorName, authorAvatar);
    }
}
