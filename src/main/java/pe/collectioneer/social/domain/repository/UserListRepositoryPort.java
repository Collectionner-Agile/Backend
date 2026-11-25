package pe.collectioneer.social.domain.repository;

import java.util.Collection;
import java.util.List;

/**
 * A user's saved list of things by id: favorite pieces or watched auctions. Adding twice or
 * removing what is not there is not an error (requests can be retried safely).
 */
public interface UserListRepositoryPort {

    /** Ids in the user's list, most recently added first. */
    List<Long> idsOf(Long userId);

    void add(Long userId, Long itemId);

    void addAll(Long userId, Collection<Long> itemIds);

    void remove(Long userId, Long itemId);

    /** Users who have this item in their list. */
    List<Long> usersWith(Long itemId);
}
