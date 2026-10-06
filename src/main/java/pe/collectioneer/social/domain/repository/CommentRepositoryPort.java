package pe.collectioneer.social.domain.repository;

import pe.collectioneer.social.domain.model.Comment;

import java.util.List;

public interface CommentRepositoryPort {
    Comment save(Comment comment);
    java.util.Optional<Comment> findById(Long id);
    List<Comment> findByTarget(String targetType, Long targetId);
    void deleteById(Long id);
    void deleteByTarget(String targetType, Long targetId);
}
