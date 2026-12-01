package pe.collectioneer.exchange.application.usecase;

import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * Locks several pieces always in the same order (by id), so two exchange operations that need the
 * same pieces wait for each other instead of deadlocking. A piece that does not exist is absent.
 */
final class PieceLocks {

    private PieceLocks() {
    }

    static Map<Long, CollectibleItem> lock(CollectibleRepositoryPort collectibles, Collection<Long> ids) {
        Map<Long, CollectibleItem> locked = new LinkedHashMap<>();
        for (Long id : new TreeSet<>(ids)) {
            collectibles.findByIdForUpdate(id).ifPresent(piece -> locked.put(id, piece));
        }
        return locked;
    }
}
