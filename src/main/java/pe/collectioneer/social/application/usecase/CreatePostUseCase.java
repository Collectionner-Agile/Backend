package pe.collectioneer.social.application.usecase;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.shared.domain.EntityNotFoundException;
import pe.collectioneer.shared.infrastructure.security.SecurityUtils;
import pe.collectioneer.social.application.dto.CreatePostRequest;
import pe.collectioneer.social.application.dto.PostResponse;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

import java.util.Optional;

@Service
public class CreatePostUseCase {

    private final PostRepositoryPort postRepository;
    private final CommunityRepositoryPort communityRepository;
    private final UserRepositoryPort userRepository;
    private final CommunityWriteAccess writeAccess;

    public CreatePostUseCase(
            PostRepositoryPort postRepository,
            CommunityRepositoryPort communityRepository,
            UserRepositoryPort userRepository,
            CommunityWriteAccess writeAccess) {
        this.writeAccess = writeAccess;
        this.postRepository = postRepository;
        this.communityRepository = communityRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public PostResponse execute(CreatePostRequest request) {
        Long currentUserId = SecurityUtils.getRequiredCurrentUserId();

        Community community = communityRepository.findById(request.communityId())
                .orElseThrow(() -> new EntityNotFoundException("Comunidad", request.communityId()));
        writeAccess.requireMember(community.getId(), currentUserId);

        Post newPost = Post.createNew(
                community.getId(),
                currentUserId,
                request.title(),
                request.content()
        );

        Post savedPost = postRepository.save(newPost);

        community.incrementPostCount();
        communityRepository.save(community);

        Optional<UserAccount> authorOpt = userRepository.findById(currentUserId);
        String authorName = authorOpt.map(UserAccount::getUsername).orElse("collector_" + currentUserId);
        String authorAvatar = authorOpt.map(UserAccount::getAvatarUrl).orElse(null);

        return PostResponse.fromDomain(savedPost, authorName, authorAvatar);
    }
}
