package pe.collectioneer.social.domain.repository;

import pe.collectioneer.social.domain.model.Post;

import java.util.List;
import java.util.Optional;

public interface PostRepositoryPort {
    Post save(Post post);
    Optional<Post> findById(Long id);
    List<Post> findByCommunityId(Long communityId);
    List<Post> searchByTerm(String term);
    void deleteById(Long id);
}
