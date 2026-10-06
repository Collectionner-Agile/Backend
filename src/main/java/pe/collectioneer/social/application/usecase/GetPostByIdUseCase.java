package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.social.application.dto.PostResponse;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

import java.util.Optional;

@Service
public class GetPostByIdUseCase {

    private final PostRepositoryPort postRepository;
    private final UserRepositoryPort userRepository;

    public GetPostByIdUseCase(PostRepositoryPort postRepository, UserRepositoryPort userRepository) {
        this.postRepository = postRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public PostResponse execute(Long id) {
        Post post = postRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Publicación", id));

        Optional<UserAccount> authorOpt = userRepository.findById(post.getAuthorId());
        String authorName = authorOpt.map(UserAccount::getUsername).orElse("collector_" + post.getAuthorId());
        String authorAvatar = authorOpt.map(UserAccount::getAvatarUrl).orElse(null);

        return PostResponse.fromDomain(post, authorName, authorAvatar);
    }
}
