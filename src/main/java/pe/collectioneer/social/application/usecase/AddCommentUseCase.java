package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.application.dto.CommentResponse;
import pe.collectioneer.social.application.dto.CreateCommentRequest;
import pe.collectioneer.social.domain.model.Comment;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.CommentRepositoryPort;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

import java.util.Optional;

@Service
public class AddCommentUseCase {

    private final CommentRepositoryPort commentRepository;
    private final PostRepositoryPort postRepository;
    private final UserRepositoryPort userRepository;

    public AddCommentUseCase(
            CommentRepositoryPort commentRepository,
            PostRepositoryPort postRepository,
            UserRepositoryPort userRepository) {
        this.commentRepository = commentRepository;
        this.postRepository = postRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CommentResponse execute(String targetType, Long targetId, CreateCommentRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Comment newComment = Comment.create(currentUserId, targetType, targetId, request.body());
        Comment saved = commentRepository.save(newComment);

        if ("POST".equalsIgnoreCase(targetType)) {
            postRepository.findById(targetId).ifPresent(p -> {
                p.incrementComments();
                postRepository.save(p);
            });
        }

        Optional<UserAccount> userOpt = userRepository.findById(currentUserId);
        String authorName = userOpt.map(UserAccount::getUsername).orElse("collector_" + currentUserId);
        String avatarUrl = userOpt.map(UserAccount::getAvatarUrl).orElse(null);

        return CommentResponse.fromDomain(saved, authorName, avatarUrl);
    }
}
