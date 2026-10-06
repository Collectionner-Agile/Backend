package pe.collectioneer.identity.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pe.collectioneer.shared.domain.BusinessRuleValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UserAccountTest {

    @Test
    @DisplayName("createNew creates a valid UserAccount with defaults")
    void shouldCreateNewUserAccountSuccessfully() {
        UserAccount user = UserAccount.createNew("johndoe", "john@example.com", "$2a$12$hash", "John Doe");

        assertThat(user.getUsername()).isEqualTo("johndoe");
        assertThat(user.getEmail()).isEqualTo("john@example.com");
        assertThat(user.getName()).isEqualTo("John Doe");
        assertThat(user.getPasswordHash()).isEqualTo("$2a$12$hash");
        assertThat(user.getRole()).isEqualTo(UserRole.ROLE_USER);
        assertThat(user.getAvatarUrl()).isNotBlank();
        assertThat(user.getMemberSince()).isNotNull();
    }

    @Test
    @DisplayName("Username and email are normalized to lowercase and trimmed")
    void shouldNormalizeUsernameAndEmail() {
        UserAccount user = UserAccount.createNew("  JohnDoe_99  ", "  JOHN@Example.COM  ", "hash", "John Doe");

        assertThat(user.getUsername()).isEqualTo("johndoe_99");
        assertThat(user.getEmail()).isEqualTo("john@example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "user with spaces", "user@invalid", "", "this_is_an_extremely_long_username_exceeding_thirty_chars"})
    @DisplayName("Invalid usernames must throw BusinessRuleValidationException")
    void shouldRejectInvalidUsernames(String invalidUsername) {
        assertThatThrownBy(() -> UserAccount.createNew(invalidUsername, "valid@email.com", "hash", "Valid Name"))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_USERNAME");
    }

    @ParameterizedTest
    @ValueSource(strings = {"plainaddress", "@missingusername.com", "missing.domain@", ""})
    @DisplayName("Invalid emails must throw BusinessRuleValidationException")
    void shouldRejectInvalidEmails(String invalidEmail) {
        assertThatThrownBy(() -> UserAccount.createNew("validuser", invalidEmail, "hash", "Valid Name"))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_EMAIL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "a"})
    @DisplayName("Invalid names must throw BusinessRuleValidationException")
    void shouldRejectInvalidNames(String invalidName) {
        assertThatThrownBy(() -> UserAccount.createNew("validuser", "valid@email.com", "hash", invalidName))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_NAME");
    }

    @Test
    @DisplayName("updatePassword should update hash and not allow blank")
    void shouldUpdatePassword() {
        UserAccount user = UserAccount.createNew("validuser", "valid@email.com", "hash1", "Valid Name");
        user.updatePassword("newHash123");

        assertThat(user.getPasswordHash()).isEqualTo("newHash123");

        assertThatThrownBy(() -> user.updatePassword("   "))
                .isInstanceOf(BusinessRuleValidationException.class);
    }

    @Test
    @DisplayName("updateProfile should update name and bio while validating name")
    void shouldUpdateProfile() {
        UserAccount user = UserAccount.createNew("validuser", "valid@email.com", "hash", "Original Name");
        user.updateProfile("Updated Name", "New Bio", "Lima, Perú", "https://avatar.url");

        assertThat(user.getName()).isEqualTo("Updated Name");
        assertThat(user.getBio()).isEqualTo("New Bio");
        assertThat(user.getLocation()).isEqualTo("Lima, Perú");
        assertThat(user.getAvatarUrl()).isEqualTo("https://avatar.url");

        assertThatThrownBy(() -> user.updateProfile("x", "bio", "loc", null))
                .isInstanceOf(BusinessRuleValidationException.class)
                .hasFieldOrPropertyWithValue("errorCode", "INVALID_NAME");
    }
}
