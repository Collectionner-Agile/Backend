package pe.collectioneer.social.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.social.domain.model.Post;
import pe.collectioneer.social.domain.repository.PostRepositoryPort;

import java.util.List;
import java.util.Optional;

@Component
public class PostRepositoryAdapter implements PostRepositoryPort {

    private final SpringDataPostRepository springDataRepo;

    public PostRepositoryAdapter(SpringDataPostRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Post save(Post post) {
        PostJpaEntity entity = toEntity(post);
        PostJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<Post> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public List<Post> findByCommunityId(Long communityId) {
        return springDataRepo.findByCommunityIdOrderByCreatedAtDesc(communityId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Post> searchByTerm(String term) {
        return springDataRepo.searchByTerm(term).stream().map(this::toDomain).toList();
    }

    @Override
    public void addToCommentCount(Long postId, int delta) {
        springDataRepo.addToCommentCount(postId, delta);
    }

    @Override
    public void deleteById(Long id) {
        springDataRepo.deleteById(id);
    }

    private PostJpaEntity toEntity(Post domain) {
        return new PostJpaEntity(
                domain.getId(),
                domain.getCommunityId(),
                domain.getAuthorId(),
                domain.getTitle(),
                domain.getContent(),
                domain.getLikesCount(),
                domain.getCommentsCount(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
    }

    private Post toDomain(PostJpaEntity entity) {
        return new Post(
                entity.getId(),
                entity.getCommunityId(),
                entity.getAuthorId(),
                entity.getTitle(),
                entity.getContent(),
                entity.getLikesCount(),
                entity.getCommentsCount(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
