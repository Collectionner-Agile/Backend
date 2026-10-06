package pe.collectioneer.community.domain.model;

import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

public class Community {

    private Long id;
    private String name;
    private String description;
    private String imageUrl;
    private Long founderId;
    private int memberCount;
    private int postCount;
    private Set<Long> memberIds;
    private Instant createdAt;

    public Community(
            Long id,
            String name,
            String description,
            String imageUrl,
            Long founderId,
            int memberCount,
            int postCount,
            Set<Long> memberIds,
            Instant createdAt) {

        if (name == null || name.isBlank()) {
            throw new BusinessRuleValidationException("El nombre de la comunidad no puede estar vacío.", "INVALID_COMMUNITY_NAME");
        }
        if (description == null || description.isBlank()) {
            throw new BusinessRuleValidationException("La descripción de la comunidad no puede estar vacía.", "INVALID_COMMUNITY_DESCRIPTION");
        }

        this.id = id;
        this.name = name.trim();
        this.description = description.trim();
        this.imageUrl = imageUrl != null && !imageUrl.isBlank() ? imageUrl.trim() : "/assets/categories/collectibles-index.svg";
        this.founderId = founderId;
        this.memberCount = Math.max(1, memberCount);
        this.postCount = Math.max(0, postCount);
        this.memberIds = memberIds != null ? new HashSet<>(memberIds) : new HashSet<>();
        this.createdAt = createdAt != null ? createdAt : Instant.now();
    }

    public static Community createNew(String name, String description, String imageUrl, Long founderId) {
        Set<Long> initialMembers = new HashSet<>();
        if (founderId != null) {
            initialMembers.add(founderId);
        }
        return new Community(
                null,
                name,
                description,
                imageUrl,
                founderId,
                1,
                0,
                initialMembers,
                Instant.now()
        );
    }

    public boolean addMember(Long userId) {
        if (userId != null && this.memberIds.add(userId)) {
            this.memberCount = this.memberIds.size();
            return true;
        }
        return false;
    }

    public boolean removeMember(Long userId) {
        if (userId != null && this.memberIds.remove(userId)) {
            this.memberCount = this.memberIds.size();
            return true;
        }
        return false;
    }

    public void updateDetails(String name, String description, String imageUrl) {
        if (name == null || name.isBlank()) {
            throw new BusinessRuleValidationException("El nombre de la comunidad no puede estar vacío.", "INVALID_COMMUNITY_NAME");
        }
        if (description == null || description.isBlank()) {
            throw new BusinessRuleValidationException("La descripción de la comunidad no puede estar vacía.", "INVALID_COMMUNITY_DESCRIPTION");
        }
        this.name = name.trim();
        this.description = description.trim();
        if (imageUrl != null && !imageUrl.isBlank()) {
            this.imageUrl = imageUrl.trim();
        }
    }

    public void incrementPostCount() {
        this.postCount++;
    }

    public boolean isMember(Long userId) {
        return userId != null && this.memberIds.contains(userId);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getImageUrl() { return imageUrl; }
    public Long getFounderId() { return founderId; }
    public int getMemberCount() { return memberCount; }
    public int getPostCount() { return postCount; }
    public Set<Long> getMemberIds() { return memberIds; }
    public Instant getCreatedAt() { return createdAt; }
}
