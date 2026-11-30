package pe.collectioneer.social.application.usecase;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.domain.model.Comment;
import pe.collectioneer.social.domain.repository.CommentRepositoryPort;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

@Service
public class DeleteCommentUseCase {

    private final CommentRepositoryPort commentRepository;

    private final PostRepositoryPort postRepository;

    public DeleteCommentUseCase(CommentRepositoryPort commentRepository, PostRepositoryPort postRepository) {
        this.commentRepository = commentRepository;
        this.postRepository = postRepository;
    }

    @Transactional
    public void execute(Long commentId) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new EntityNotFoundException("Comentario no encontrado con ID: " + commentId));

        if (!comment.getAuthorId().equals(currentUserId)) {
            throw new AccessDeniedException("No tienes permisos para eliminar este comentario.");
        }

        commentRepository.deleteById(commentId);
        if ("POST".equalsIgnoreCase(comment.getTargetType())) {
            postRepository.addToCommentCount(comment.getTargetId(), -1);
        }
    }
}
