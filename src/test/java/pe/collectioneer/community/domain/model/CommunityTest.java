package pe.collectioneer.community.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommunityTest {

    @Test
    @DisplayName("createNew initializes community with founder as first member")
    void shouldCreateCommunitySuccessfully() {
        Community community = Community.createNew(
                "Gremio Numismático",
                "Coleccionistas de monedas virreinales y republicanas",
                "https://image.url",
                10L
        );

        assertThat(community.getName()).isEqualTo("Gremio Numismático");
        assertThat(community.getDescription()).isEqualTo("Coleccionistas de monedas virreinales y republicanas");
        assertThat(community.getFounderId()).isEqualTo(10L);
        assertThat(community.getMemberCount()).isEqualTo(1);
        assertThat(community.getPostCount()).isZero();
        assertThat(community.isMember(10L)).isTrue();
    }

    @Test
    @DisplayName("Should reject blank name")
    void shouldRejectBlankName() {
        assertThatThrownBy(() -> Community.createNew("   ", "Valid desc", null, 1L))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_COMMUNITY_NAME");
    }

    @Test
    @DisplayName("Should reject blank description")
    void shouldRejectBlankDescription() {
        assertThatThrownBy(() -> Community.createNew("Valid name", "   ", null, 1L))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_COMMUNITY_DESCRIPTION");
    }

    @Test
    @DisplayName("addMember adds user to membership and updates member count")
    void shouldAddMember() {
        Community community = Community.createNew("Name", "Desc", null, 1L);

        boolean added = community.addMember(2L);
        assertThat(added).isTrue();
        assertThat(community.isMember(2L)).isTrue();
        assertThat(community.getMemberCount()).isEqualTo(2);

        // Adding already existing member returns false
        boolean addedAgain = community.addMember(2L);
        assertThat(addedAgain).isFalse();
        assertThat(community.getMemberCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("incrementPostCount updates count")
    void shouldIncrementPostCount() {
        Community community = Community.createNew("Name", "Desc", null, 1L);
        community.incrementPostCount();
        community.incrementPostCount();
        assertThat(community.getPostCount()).isEqualTo(2);
    }
}
