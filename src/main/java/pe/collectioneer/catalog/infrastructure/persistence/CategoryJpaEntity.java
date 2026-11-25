package pe.collectioneer.catalog.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "categories")
public class CategoryJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, unique = true, length = 60)
    private String slug;

    @Column(name = "name_es", nullable = false, length = 100)
    private String nameEs;

    @Column(name = "name_en", nullable = false, length = 100)
    private String nameEn;

    @Column(name = "description", length = 400)
    private String description;

    /** Pipe-separated; see {@link CategoryRepositoryAdapter}. */
    @Column(name = "aliases", columnDefinition = "TEXT")
    private String aliases;

    @Column(name = "position", nullable = false)
    private int position;

    protected CategoryJpaEntity() {
    }

    CategoryJpaEntity(String slug) {
        this.slug = slug;
    }

    void update(String nameEs, String nameEn, String description, String aliases, int position) {
        this.nameEs = nameEs;
        this.nameEn = nameEn;
        this.description = description;
        this.aliases = aliases;
        this.position = position;
    }

    public Long getId() { return id; }
    public String getSlug() { return slug; }
    public String getNameEs() { return nameEs; }
    public String getNameEn() { return nameEn; }
    public String getDescription() { return description; }
    public String getAliases() { return aliases; }
    public int getPosition() { return position; }
}
