package pe.collectioneer.catalog.application.usecase;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.collectioneer.catalog.application.dto.CollectibleResponse;
import pe.collectioneer.catalog.application.dto.CreateCollectibleRequest;
import pe.collectioneer.catalog.domain.model.CollectibleItem;
import pe.collectioneer.catalog.domain.repository.CollectibleRepositoryPort;
import pe.collectioneer.identity.domain.model.UserAccount;
import pe.collectioneer.identity.domain.repository.UserRepositoryPort;
import pe.collectioneer.recognition.domain.repository.RecognitionAnalysisRepositoryPort;
import pe.collectioneer.shared.infrastructure.security.UserPrincipal;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreateCollectibleUseCaseTest {

    @Mock
    private CollectibleRepositoryPort collectibleRepository;

    @Mock
    private UserRepositoryPort userRepository;

    @Mock
    private RecognitionAnalysisRepositoryPort recognitionAnalyses;

    @Mock
    private pe.collectioneer.recognition.domain.repository.ConditionAssessmentRepositoryPort conditionAssessments;

    private CreateCollectibleUseCase createCollectibleUseCase;

    @BeforeEach
    void setUp() {
        createCollectibleUseCase = new CreateCollectibleUseCase(collectibleRepository, userRepository, recognitionAnalyses,
                conditionAssessments);

        UserPrincipal principal = new UserPrincipal(15L, "art_curator", "curator@example.com", "pass", "ROLE_USER");
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CreateCollectibleUseCase enforces current user ownership and creates item")
    void shouldCreateCollectibleSuccessfully() {
        CreateCollectibleRequest request = new CreateCollectibleRequest(
                1L,
                "Óleo Colonial Cuzqueño Siglo XVIII",
                "Pintura virreinal al óleo sobre lienzo.",
                999L, // Intentionally spoofed ID, should be ignored for authenticated user ID (15)
                new BigDecimal("8500.00"),
                "Arte Virreinal",
                1780,
                "https://art.pe/canvas.jpg"
        );

        when(collectibleRepository.save(any(CollectibleItem.class))).thenAnswer(i -> {
            CollectibleItem item = i.getArgument(0);
            item.setId(200L);
            return item;
        });

        UserAccount user = UserAccount.createNew("art_curator", "curator@example.com", "hash", "Curator Name");
        when(userRepository.findById(15L)).thenReturn(Optional.of(user));

        CollectibleResponse response = createCollectibleUseCase.execute(request);

        assertThat(response.id()).isEqualTo(200L);
        assertThat(response.name()).isEqualTo("Óleo Colonial Cuzqueño Siglo XVIII");
        assertThat(response.ownerId()).isEqualTo(15L); // IDOR prevented: forced to authenticated user 15
        assertThat(response.ownerName()).isEqualTo("art_curator");
        assertThat(response.value()).isEqualByComparingTo("8500.00");
    }
}
