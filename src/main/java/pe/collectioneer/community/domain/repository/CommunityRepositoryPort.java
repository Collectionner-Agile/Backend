package pe.collectioneer.community.domain.repository;

import pe.collectioneer.community.domain.model.Community;

import java.util.List;
import java.util.Optional;

public interface CommunityRepositoryPort {
    Community save(Community community);
    Optional<Community> findById(Long id);
    Optional<Community> findByName(String name);
    List<Community> findAll();
    List<Community> findByUserId(Long userId);
    List<Community> searchByTerm(String term);
    boolean existsByName(String name);
    void addMembership(Long communityId, Long userId);
    void removeMembership(Long communityId, Long userId);
    boolean isMember(Long communityId, Long userId);
    void deleteById(Long id);
}
