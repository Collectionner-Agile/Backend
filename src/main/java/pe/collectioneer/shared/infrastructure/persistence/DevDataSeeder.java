package pe.collectioneer.shared.infrastructure.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.collectioneer.auction.infrastructure.persistence.AuctionJpaEntity;
import pe.collectioneer.auction.infrastructure.persistence.BidJpaEntity;
import pe.collectioneer.auction.infrastructure.persistence.SpringDataAuctionRepository;
import pe.collectioneer.auction.infrastructure.persistence.SpringDataBidRepository;
import pe.collectioneer.catalog.infrastructure.persistence.CollectibleJpaEntity;
import pe.collectioneer.catalog.infrastructure.persistence.MediaAssetJpaEntity;
import pe.collectioneer.catalog.infrastructure.persistence.SpringDataCollectibleRepository;
import pe.collectioneer.catalog.infrastructure.persistence.SpringDataMediaAssetRepository;
import pe.collectioneer.community.infrastructure.persistence.CommunityJpaEntity;
import pe.collectioneer.community.infrastructure.persistence.CommunityMemberJpaEntity;
import pe.collectioneer.community.infrastructure.persistence.SpringDataCommunityMemberRepository;
import pe.collectioneer.community.infrastructure.persistence.SpringDataCommunityRepository;
import pe.collectioneer.identity.infrastructure.persistence.SpringDataUserRepository;
import pe.collectioneer.identity.infrastructure.persistence.UserJpaEntity;
import pe.collectioneer.social.infrastructure.persistence.CommentJpaEntity;
import pe.collectioneer.social.infrastructure.persistence.PostJpaEntity;
import pe.collectioneer.social.infrastructure.persistence.ReviewJpaEntity;
import pe.collectioneer.social.infrastructure.persistence.SpringDataCommentRepository;
import pe.collectioneer.social.infrastructure.persistence.SpringDataPostRepository;
import pe.collectioneer.social.infrastructure.persistence.SpringDataReviewRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
@org.springframework.context.annotation.Profile("dev")
public class DevDataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private final SpringDataUserRepository userRepository;
    private final SpringDataCommunityRepository communityRepository;
    private final SpringDataCommunityMemberRepository memberRepository;
    private final SpringDataCollectibleRepository collectibleRepository;
    private final SpringDataMediaAssetRepository mediaAssetRepository;
    private final SpringDataAuctionRepository auctionRepository;
    private final SpringDataBidRepository bidRepository;
    private final SpringDataPostRepository postRepository;
    private final SpringDataCommentRepository commentRepository;
    private final SpringDataReviewRepository reviewRepository;
    private final PasswordEncoder passwordEncoder;

    public DevDataSeeder(
            SpringDataUserRepository userRepository,
            SpringDataCommunityRepository communityRepository,
            SpringDataCommunityMemberRepository memberRepository,
            SpringDataCollectibleRepository collectibleRepository,
            SpringDataMediaAssetRepository mediaAssetRepository,
            SpringDataAuctionRepository auctionRepository,
            SpringDataBidRepository bidRepository,
            SpringDataPostRepository postRepository,
            SpringDataCommentRepository commentRepository,
            SpringDataReviewRepository reviewRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.communityRepository = communityRepository;
        this.memberRepository = memberRepository;
        this.collectibleRepository = collectibleRepository;
        this.mediaAssetRepository = mediaAssetRepository;
        this.auctionRepository = auctionRepository;
        this.bidRepository = bidRepository;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.reviewRepository = reviewRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }

        log.info("Iniciando semillero de datos de desarrollo (DevDataSeeder)...");
        Instant now = Instant.now();
        String defaultHash = passwordEncoder.encode("secret123");

        // 1. Users
        UserJpaEntity u1 = userRepository.save(new UserJpaEntity(
                null, "collector_prime", "diego@collectioneer.art", defaultHash, "Diego Soto",
                "https://images.unsplash.com/photo-1534528741775-53994a69daeb?auto=format&fit=crop&w=400&q=80",
                "Coleccionista de consolas retro japonesas y figuras de ciencia ficción.", "Lima, Perú", "ROLE_USER",
                now.minus(730, ChronoUnit.DAYS), now.minus(730, ChronoUnit.DAYS), now
        ));

        UserJpaEntity u2 = userRepository.save(new UserJpaEntity(
                null, "galaxy_builder", "builder@galaxy.art", defaultHash, "Galaxy Builder",
                "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?auto=format&fit=crop&w=400&q=80",
                "Entusiasta de sets vintage de Star Wars y Lego UCS.", "Arequipa, Perú", "ROLE_USER",
                now.minus(365, ChronoUnit.DAYS), now.minus(365, ChronoUnit.DAYS), now
        ));

        UserJpaEntity u3 = userRepository.save(new UserJpaEntity(
                null, "poke_vault", "vault@poke.art", defaultHash, "Poke Vault",
                "https://images.unsplash.com/photo-1500648767791-00dcc994a43e?auto=format&fit=crop&w=400&q=80",
                "Cartas graduadas PSA/BGS de Pokémon y Magic.", "Cusco, Perú", "ROLE_USER",
                now.minus(180, ChronoUnit.DAYS), now.minus(180, ChronoUnit.DAYS), now
        ));

        UserJpaEntity u4 = userRepository.save(new UserJpaEntity(
                null, "horology_master", "master@horology.art", defaultHash, "Horology Master",
                "https://images.unsplash.com/photo-1472099645785-5658abf4ff4e?auto=format&fit=crop&w=400&q=80",
                "Piezas mecánicas de época y cronógrafos clásicos.", "Trujillo, Perú", "ROLE_USER",
                now.minus(90, ChronoUnit.DAYS), now.minus(90, ChronoUnit.DAYS), now
        ));

        UserJpaEntity u5 = userRepository.save(new UserJpaEntity(
                null, "retro_hunter", "hunter@retro.art", defaultHash, "Retro Hunter",
                "https://images.unsplash.com/photo-1519085360753-af0119f7cbe7?auto=format&fit=crop&w=400&q=80",
                "Cazador de cartuchos y portátiles Game Boy.", "Lima, Perú", "ROLE_USER",
                now.minus(240, ChronoUnit.DAYS), now.minus(240, ChronoUnit.DAYS), now
        ));

        // 2. Communities
        CommunityJpaEntity c1 = communityRepository.save(new CommunityJpaEntity(
                null, "Retro Gaming Perú",
                "Comunidad dedicada a la preservación, intercambio y tasación de consolas y cartuchos clásicos (NES, SNES, N64, Sega).",
                "/assets/collectibles/games/retro-console.svg", u1.getId(), 1420, 384, now
        ));

        CommunityJpaEntity c2 = communityRepository.save(new CommunityJpaEntity(
                null, "Lego & Sci-Fi Collectors",
                "Espacio para entusiastas de sets vintage de Star Wars, Space Classic y figuras UCS de colección.",
                "/assets/collectibles/figures/collector-figure.svg", u2.getId(), 890, 195, now
        ));

        CommunityJpaEntity c3 = communityRepository.save(new CommunityJpaEntity(
                null, "TCG Grail Keepers",
                "Cartas graduadas PSA/BGS de Pokémon, Magic: The Gathering y Yu-Gi-Oh! de primera edición.",
                "/assets/collectibles/cards/pokemon-card.svg", u3.getId(), 2310, 612, now
        ));

        CommunityJpaEntity c4 = communityRepository.save(new CommunityJpaEntity(
                null, "Vintage Horology & Relojes Mecánicos",
                "Piezas mecánicas de época, cronógrafos de los 60s y 70s, restauración y trazabilidad histórica.",
                "/assets/collectibles/watches/mechanical-watch.svg", u4.getId(), 640, 120, now
        ));

        // Community Memberships
        memberRepository.save(new CommunityMemberJpaEntity(c1.getId(), u1.getId(), now));
        memberRepository.save(new CommunityMemberJpaEntity(c1.getId(), u5.getId(), now));
        memberRepository.save(new CommunityMemberJpaEntity(c2.getId(), u1.getId(), now));
        memberRepository.save(new CommunityMemberJpaEntity(c2.getId(), u2.getId(), now));

        // 3. Collectibles
        CollectibleJpaEntity col1 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u1.getId(), c1.getId(),
                "The Legend of Zelda: Ocarina of Time (N64 CIB Gold Cartridge)",
                "Edición coleccionista con caja original completa, manual ilustrado y folleto de precauciones intacto. Cartucho dorado v1.0 con cánticos originales sin censura. Estado de conservación excepcional para conservadores exigentes.",
                new BigDecimal("850.00"), "Videojuegos Retro", 1998, 9.4,
                "/assets/collectibles/games/retro-console.svg", true, null,
                new BigDecimal("4.90"), 18, now, now
        ));

        CollectibleJpaEntity col2 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u2.getId(), c2.getId(),
                "LEGO Star Wars UCS Imperial Star Destroyer 75252",
                "Set definitivo Ultimate Collector Series de 4784 piezas. Incluye minifiguras exclusivas, placa informativa de exhibición y base reforzada. Sellado de fábrica en su caja de despacho original.",
                new BigDecimal("3200.00"), "Lego & Sets", 2019, 9.8,
                "/assets/collectibles/figures/collector-figure.svg", true, null,
                new BigDecimal("5.00"), 9, now, now
        ));

        CollectibleJpaEntity col3 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u3.getId(), c3.getId(),
                "Charizard Base Set 1st Edition Shadowless (PSA 8.5 NM-MT+)",
                "Santo grial del coleccionismo Pokémon. Holograma sin arañazos, centrado 55/45 casi perfecto y esquinas prístinas. Certificado y encapsulado herméticamente por PSA.",
                new BigDecimal("6500.00"), "TCG & Cartas", 1999, 8.5,
                "/assets/collectibles/cards/pokemon-card.svg", false, null,
                new BigDecimal("4.80"), 31, now, now
        ));

        CollectibleJpaEntity col4 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u4.getId(), c4.getId(),
                "Seiko 6139-6002 \"Pogue\" Chronograph Automatic 1974",
                "Primer cronógrafo automático en el espacio. Esfera amarilla original sin decoloración, bisel Pepsi pepita intacto y movimiento 6139B recientemente revisado con amplitud de 240°.",
                new BigDecimal("2900.00"), "Relojería Vintage", 1974, 8.9,
                "/assets/collectibles/watches/mechanical-watch.svg", false, null,
                new BigDecimal("4.90"), 14, now, now
        ));

        CollectibleJpaEntity col5 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u1.getId(), c1.getId(),
                "Super Mario 64 (N64 Japan First Print CIB)",
                "Edición japonesa original lanzada junto al Nintendo 64 en 1996. Arte de portada icónico exclusivo japonés. Manual a todo color con ilustraciones de Shigeru Miyamoto.",
                new BigDecimal("480.00"), "Videojuegos Retro", 1996, 9.1,
                "/assets/collectibles/games/retro-console.svg", false, null,
                new BigDecimal("4.70"), 8, now, now
        ));

        CollectibleJpaEntity col6 = collectibleRepository.save(new CollectibleJpaEntity(
                null, u5.getId(), c1.getId(),
                "Game Boy Color Pokémon Special Pikachu Edition CIB",
                "Consola portátil temática en caja original. Pantalla sin rayones ni pixeles muertos, número de serie coincidente en consola y certificado de garantía.",
                new BigDecimal("1250.00"), "Videojuegos Retro", 1999, 9.3,
                "/assets/collectibles/games/retro-console.svg", true, null,
                new BigDecimal("4.90"), 22, now, now
        ));

        // Media assets
        mediaAssetRepository.save(new MediaAssetJpaEntity(null, col1.getId(), u1.getId(), "front.jpg", "https://images.unsplash.com/photo-1607604276583-eef5d076aa5f?auto=format&fit=crop&w=1200&q=85", "image/jpeg", now));
        mediaAssetRepository.save(new MediaAssetJpaEntity(null, col2.getId(), u2.getId(), "lego_box.jpg", "https://images.unsplash.com/photo-1585366119957-e9730b6d0f60?auto=format&fit=crop&w=1200&q=85", "image/jpeg", now));
        mediaAssetRepository.save(new MediaAssetJpaEntity(null, col3.getId(), u3.getId(), "charizard_slab.jpg", "https://images.unsplash.com/photo-1613771404784-3a5686aa2be3?auto=format&fit=crop&w=1200&q=85", "image/jpeg", now));

        // 4. Auctions
        AuctionJpaEntity auc1 = auctionRepository.save(new AuctionJpaEntity(
                null, col1.getId(), c1.getId(), u1.getId(),
                new BigDecimal("500.00"), new BigDecimal("750.00"), 3,
                now.plus(7, ChronoUnit.DAYS), true, 0L, now, now
        ));
        col1.setActiveAuctionId(auc1.getId());
        collectibleRepository.save(col1);

        bidRepository.save(new BidJpaEntity(null, auc1.getId(), u5.getId(), new BigDecimal("550.00"), now.minus(2, ChronoUnit.HOURS)));
        bidRepository.save(new BidJpaEntity(null, auc1.getId(), u2.getId(), new BigDecimal("650.00"), now.minus(1, ChronoUnit.HOURS)));
        bidRepository.save(new BidJpaEntity(null, auc1.getId(), u3.getId(), new BigDecimal("750.00"), now.minus(15, ChronoUnit.MINUTES)));

        AuctionJpaEntity auc2 = auctionRepository.save(new AuctionJpaEntity(
                null, col2.getId(), c2.getId(), u2.getId(),
                new BigDecimal("2500.00"), new BigDecimal("3100.00"), 2,
                now.plus(3, ChronoUnit.DAYS), true, 0L, now, now
        ));
        col2.setActiveAuctionId(auc2.getId());
        collectibleRepository.save(col2);

        bidRepository.save(new BidJpaEntity(null, auc2.getId(), u1.getId(), new BigDecimal("2800.00"), now.minus(5, ChronoUnit.HOURS)));
        bidRepository.save(new BidJpaEntity(null, auc2.getId(), u4.getId(), new BigDecimal("3100.00"), now.minus(45, ChronoUnit.MINUTES)));

        AuctionJpaEntity auc3 = auctionRepository.save(new AuctionJpaEntity(
                null, col6.getId(), c1.getId(), u5.getId(),
                new BigDecimal("800.00"), new BigDecimal("1150.00"), 3,
                now.plus(5, ChronoUnit.DAYS), true, 0L, now, now
        ));
        col6.setActiveAuctionId(auc3.getId());
        collectibleRepository.save(col6);

        // 5. Posts & Comments
        PostJpaEntity p1 = postRepository.save(new PostJpaEntity(
                null, c1.getId(), u1.getId(),
                "Guía de autenticación de cartuchos N64: Cómo detectar reproducciones",
                "Comparto los puntos clave para verificar un cartucho original: peso en báscula de precisión, textura del plástico del molde frontal, color de la placa PCB interna...",
                45, 12, now.minus(2, ChronoUnit.DAYS), now.minus(2, ChronoUnit.DAYS)
        ));

        postRepository.save(new PostJpaEntity(
                null, c2.getId(), u2.getId(),
                "Construcción finalizada: UCS Imperial Star Destroyer 75252",
                "Tras más de 18 horas de armado distribuido en 4 fines de semana, finalmente la nave insignia imperial está exhibida. El soporte interno de Technic es una obra maestra de ingeniería.",
                82, 19, now.minus(1, ChronoUnit.DAYS), now.minus(1, ChronoUnit.DAYS)
        ));

        commentRepository.save(new CommentJpaEntity(
                null, u5.getId(), "POST", p1.getId(),
                "Excelente aporte Diego. El detalle del pinout en la placa es infalible para no ser engañado.",
                now.minus(1, ChronoUnit.DAYS)
        ));

        // Reviews
        reviewRepository.save(new ReviewJpaEntity(
                null, col1.getId(), u5.getId(), 5,
                "Pieza legendaria en un estado inmejorable. Vendedor totalmente recomendado.",
                now.minus(10, ChronoUnit.DAYS), now.minus(10, ChronoUnit.DAYS)
        ));

        log.info("Datos de desarrollo sembrados exitosamente (5 usuarios, 4 comunidades, 6 coleccionables, 3 subastas, posts y reseñas).");
    }
}
