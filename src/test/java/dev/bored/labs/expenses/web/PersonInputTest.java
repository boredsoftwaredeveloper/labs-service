package dev.bored.labs.expenses.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

class PersonInputTest {

    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private PersonInput read(String json) throws Exception {
        return mapper.readValue(json, PersonInput.class);
    }

    private Set<ConstraintViolation<PersonInput>> violations(String name, String email) {
        PersonInput input = new PersonInput();
        input.setName(name);
        if (email != null) {
            input.setEmail(email);
        }
        return validator.validate(input);
    }

    @Test
    void anEmailThatIsLeftOutIsNotPresentSoTheStoredOneIsKept() throws Exception {
        PersonInput input = read("{\"name\":\"Ben\"}");

        assertThat(input.getName()).isEqualTo("Ben");
        assertThat(input.isEmailPresent()).isFalse();
        assertThat(input.getEmail()).isNull();
    }

    @Test
    void anEmailThatIsNullIsPresentSoTheStoredOneIsRemoved() throws Exception {
        PersonInput input = read("{\"name\":\"Ben\",\"email\":null}");

        assertThat(input.isEmailPresent()).isTrue();
        assertThat(input.getEmail()).isNull();
    }

    @Test
    void anEmailThatIsAStringIsPresentSoTheStoredOneIsReplaced() throws Exception {
        PersonInput input = read("{\"name\":\"Ben\",\"email\":\"ben@example.com\"}");

        assertThat(input.isEmailPresent()).isTrue();
        assertThat(input.getEmail()).isEqualTo("ben@example.com");
    }

    @Test
    void unknownPropertiesAndTheFlagThemselvesAreIgnored() throws Exception {
        PersonInput input = read("{\"name\":\"Ben\",\"isSelf\":true,\"emailPresent\":true}");

        assertThat(input.isEmailPresent()).isFalse();
    }

    @Test
    void aNormalPersonIsValidWithOrWithoutAnEmail() {
        assertThat(violations("Ben", null)).isEmpty();
        assertThat(violations("Ben K.", "ben@example.com")).isEmpty();
        assertThat(violations("x".repeat(60), null)).isEmpty();
        assertThat(violations("Ben", "a@b")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\u0007", "Be\nn", "Be\tn", "\u2003", "\u00a0", "\u0085", "\u007f"})
    void aNameThatIsBlankOrHasControlCharactersIsRefused(String name) {
        assertThat(violations(name, null)).isNotEmpty();
    }

    @Test
    void aNameIsOneToSixtyCharacters() {
        assertThat(violations(null, null)).isNotEmpty();
        assertThat(violations("x".repeat(61), null)).isNotEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "ben", "ben@", "@example.com", "ben @example.com", "ben@exa mple.com"})
    void anEmailThatIsNotAnAddressIsRefused(String email) {
        assertThat(violations("Ben", email)).isNotEmpty();
    }

    @Test
    void anEmailIsAtMostTwoHundredFiftyFourCharacters() {
        String tooLong = "a".repeat(250) + "@b.co";

        assertThat(violations("Ben", tooLong)).isNotEmpty();
    }

    @Test
    void aViolationNeverCarriesTheValueThatWasSent() {
        String secret = "secret-name-\u0007";

        String messages = violations(secret, "not-an-email-secret").stream()
                .map(ConstraintViolation::getMessage).reduce("", String::concat);

        assertThat(messages).isNotEmpty().doesNotContain("secret");
    }
}
