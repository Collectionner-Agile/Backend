package pe.collectioneer.social.infrastructure.persistence;

import org.springframework.stereotype.Component;
import pe.collectioneer.social.domain.model.Comment;
import pe.collectioneer.social.domain.repository.CommentRepositoryPort;

import java.util.List;

@Component
public class CommentRepositoryAdapter implements CommentRepositoryPort {

    private final SpringDataCommentRepository springDataRepo;

    public CommentRepositoryAdapter(SpringDataCommentRepository springDataRepo) {
        this.springDataRepo = springDataRepo;
    }

    @Override
    public Comment save(Comment comment) {
        CommentJpaEntity entity = toEntity(comment);
        CommentJpaEntity saved = springDataRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public java.util.Optional<Comment> findById(Long id) {
        return springDataRepo.findById(id).map(this::toDomain);
    }

    @Override
    public List<Comment> findByTarget(String targetType, Long targetId) {
        return springDataRepo.findByTargetTypeAndTargetIdOrderByCreatedAtAsc(targetType.toUpperCase(), targetId)
                .stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    public void deleteById(Long id) {
        springDataRepo.deleteById(id);
    }

    @Override
    public void deleteByTarget(String targetType, Long targetId) {
        springDataRepo.deleteByTargetTypeAndTargetId(targetType.toUpperCase(), targetId);
    }

    private CommentJpaEntity toEntity(Comment domain) {
        return new CommentJpaEntity(
                domain.getId(),
                domain.getAuthorId(),
                domain.getTargetType(),
                domain.getTargetId(),
                domain.getBody(),
                domain.getCreatedAt()
        );
    }

    private Comment toDomain(CommentJpaEntity entity) {
        return new Comment(
                entity.getId(),
                entity.getAuthorId(),
                entity.getTargetType(),
                entity.getTargetId(),
                entity.getBody(),
                entity.getCreatedAt()
        );
    }
}
