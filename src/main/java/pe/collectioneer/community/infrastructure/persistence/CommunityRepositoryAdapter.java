package pe.collectioneer.community.infrastructure.persistence;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.community.domain.model.Community;
import pe.collectioneer.community.domain.repository.CommunityRepositoryPort;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class CommunityRepositoryAdapter implements CommunityRepositoryPort {

    private final SpringDataCommunityRepository communityRepo;
    private final SpringDataCommunityMemberRepository memberRepo;

    public CommunityRepositoryAdapter(
            SpringDataCommunityRepository communityRepo,
            SpringDataCommunityMemberRepository memberRepo) {
        this.communityRepo = communityRepo;
        this.memberRepo = memberRepo;
    }

    @Override
    public Community save(Community community) {
        CommunityJpaEntity entity = toEntity(community);
        CommunityJpaEntity saved = communityRepo.save(entity);
        return toDomain(saved);
    }

    @Override
    public Optional<Community> findById(Long id) {
        return communityRepo.findById(id).map(this::toDomain);
    }

    @Override
    public Optional<Community> findByName(String name) {
        return communityRepo.findByNameIgnoreCase(name).map(this::toDomain);
    }

    @Override
    public List<Community> findAll() {
        return communityRepo.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public List<Community> findByUserId(Long userId) {
        return communityRepo.findByUserId(userId).stream().map(this::toDomain).toList();
    }

    @Override
    public List<Community> searchByTerm(String term) {
        return communityRepo.searchByTerm(term).stream().map(this::toDomain).toList();
    }

    @Override
    public boolean existsByName(String name) {
        return communityRepo.existsByNameIgnoreCase(name);
    }

    @Override
    @Transactional
    public void addMembership(Long communityId, Long userId) {
        if (!memberRepo.existsByCommunityIdAndUserId(communityId, userId)) {
            memberRepo.save(new CommunityMemberJpaEntity(communityId, userId, Instant.now()));
            communityRepo.findById(communityId).ifPresent(c -> {
                c.setMemberCount(c.getMemberCount() + 1);
                communityRepo.save(c);
            });
        }
    }

    @Override
    @Transactional
    public void removeMembership(Long communityId, Long userId) {
        if (memberRepo.existsByCommunityIdAndUserId(communityId, userId)) {
            memberRepo.deleteByCommunityIdAndUserId(communityId, userId);
            communityRepo.findById(communityId).ifPresent(c -> {
                c.setMemberCount(Math.max(0, c.getMemberCount() - 1));
                communityRepo.save(c);
            });
        }
    }

    @Override
    public boolean isMember(Long communityId, Long userId) {
        if (userId == null) return false;
        return memberRepo.existsByCommunityIdAndUserId(communityId, userId);
    }

    @Override
    @Transactional
    public void deleteById(Long id) {
        memberRepo.deleteByCommunityId(id);
        communityRepo.deleteById(id);
    }

    private CommunityJpaEntity toEntity(Community domain) {
        return new CommunityJpaEntity(
                domain.getId(),
                domain.getName(),
                domain.getDescription(),
                domain.getImageUrl(),
                domain.getFounderId(),
                domain.getMemberCount(),
                domain.getPostCount(),
                domain.getCreatedAt()
        );
    }

    private Community toDomain(CommunityJpaEntity entity) {
        Set<Long> members = memberRepo.findByCommunityId(entity.getId()).stream()
                .map(CommunityMemberJpaEntity::getUserId)
                .collect(Collectors.toSet());

        return new Community(
                entity.getId(),
                entity.getName(),
                entity.getDescription(),
                entity.getImageUrl(),
                entity.getFounderId(),
                entity.getMemberCount(),
                entity.getPostCount(),
                members,
                entity.getCreatedAt()
        );
    }
}
