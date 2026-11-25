package pe.collectioneer.catalog.infrastructure.persistence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.collectioneer.catalog.domain.model.Category;
import pe.collectioneer.catalog.domain.repository.CategoryRepositoryPort;
import pe.collectioneer.catalog.domain.service.CategoryResolver;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the {@code categories} table equal to {@code taxonomy/categories-v1.json} (the single
 * source of truth, also read by ml/) and links pieces whose free-text category matches an entry.
 * Idempotent; runs at every startup before anything reads the taxonomy.
 */
@Component
@Order(-10)
public class CategoryTaxonomySeeder implements ApplicationRunner {

    static final String RESOURCE = "taxonomy/categories-v1.json";
    private static final Logger log = LoggerFactory.getLogger(CategoryTaxonomySeeder.class);

    private final CategoryRepositoryPort categories;
    private final SpringDataCollectibleRepository collectibles;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactions;

    public CategoryTaxonomySeeder(
            CategoryRepositoryPort categories,
            SpringDataCollectibleRepository collectibles,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager) {
        this.categories = categories;
        this.collectibles = collectibles;
        this.objectMapper = objectMapper;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        List<Category> taxonomy = load();
        transactions.executeWithoutResult(status -> taxonomy.forEach(categories::upsert));

        CategoryResolver resolver = categories.resolver();
        Integer linked = transactions.execute(status -> {
            int total = 0;
            for (String text : collectibles.findUnmappedCategories()) {
                total += resolver.resolve(text)
                        .map(category -> collectibles.assignCategory(text, category.id()))
                        .orElse(0);
            }
            return total;
        });
        if (linked != null && linked > 0) log.info("Linked {} collectibles to the category taxonomy", linked);
    }

    List<Category> load() throws IOException {
        try (InputStream in = new ClassPathResource(RESOURCE).getInputStream()) {
            JsonNode root = objectMapper.readTree(in);
            List<Category> result = new ArrayList<>();
            int position = 0;
            for (JsonNode node : root.path("categories")) {
                List<String> aliases = new ArrayList<>();
                node.path("aliases").forEach(alias -> aliases.add(alias.asText()));
                result.add(new Category(null, node.path("slug").asText(), node.path("name_es").asText(),
                        node.path("name_en").asText(), node.path("description").asText(null), aliases, position++));
            }
            return result;
        }
    }
}
