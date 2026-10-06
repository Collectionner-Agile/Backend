package pe.collectioneer.social.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.CommentRepositoryPort;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

@Service
public class DeletePostUseCase {

    private final PostRepositoryPort postRepository;
    private final CommentRepositoryPort commentRepository;

    public DeletePostUseCase(
            PostRepositoryPort postRepository,
            CommentRepositoryPort commentRepository) {
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
    }

    @Transactional
    public void execute(Long postId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new EntityNotFoundException("Publicación no encontrada con ID: " + postId));

        if (!post.getAuthorId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar esta publicación.");
        }

        // Clean up all comments associated with this post
        commentRepository.deleteByTarget("POST", postId);

        postRepository.deleteById(postId);
    }
}
