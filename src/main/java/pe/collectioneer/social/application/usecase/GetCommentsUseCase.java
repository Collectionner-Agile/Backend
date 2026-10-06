package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.social.application.dto.CommentResponse;
import pe.collectioneer.social.domain.model.Comment;
import pe.collectioneer.social.domain.repository.CommentRepositoryPort;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class GetCommentsUseCase {

    private final CommentRepositoryPort commentRepository;
    private final UserRepositoryPort userRepository;

    public GetCommentsUseCase(CommentRepositoryPort commentRepository, UserRepositoryPort userRepository) {
        this.commentRepository = commentRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<CommentResponse> execute(String targetType, Long targetId) {
        List<Comment> comments = commentRepository.findByTarget(targetType, targetId);

        Map<Long, Optional<UserAccount>> userCache = comments.stream()
                .map(Comment::getAuthorId)
                .distinct()
                .collect(Collectors.toMap(id -> id, userRepository::findById));

        return comments.stream()
                .map(c -> {
                    Optional<UserAccount> userOpt = userCache.get(c.getAuthorId());
                    String authorName = userOpt.map(UserAccount::getUsername).orElse("collector_" + c.getAuthorId());
                    String avatarUrl = userOpt.map(UserAccount::getAvatarUrl).orElse(null);
                    return CommentResponse.fromDomain(c, authorName, avatarUrl);
                })
                .toList();
    }
}
