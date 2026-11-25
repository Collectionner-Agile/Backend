package pe.collectioneer.catalog.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Fills {@code collectibles.search_text} for rows written before V9 or by plain SQL (Flyway seed
 * scripts). Rows saved through JPA get it from the entity callbacks, so after the first run this
 * finds nothing.
 */
@Component
@Order(0)
public class CollectibleSearchTextBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CollectibleSearchTextBackfill.class);
    private static final int BATCH = 200;

    private final SpringDataCollectibleRepository collectibles;
    private final TransactionTemplate transactions;

    public CollectibleSearchTextBackfill(SpringDataCollectibleRepository collectibles, PlatformTransactionManager transactionManager) {
        this.collectibles = collectibles;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        int total = 0;
        while (true) {
            Integer filled = transactions.execute(status -> {
                List<CollectibleJpaEntity> batch = collectibles.findBySearchTextIsNull(PageRequest.of(0, BATCH));
                batch.forEach(CollectibleJpaEntity::refreshSearchText);
                collectibles.saveAll(batch);
                return batch.size();
            });
            if (filled == null || filled == 0) break;
            total += filled;
            if (filled < BATCH) break;
        }
        if (total > 0) log.info("Filled search_text for {} collectibles", total);
    }
}
