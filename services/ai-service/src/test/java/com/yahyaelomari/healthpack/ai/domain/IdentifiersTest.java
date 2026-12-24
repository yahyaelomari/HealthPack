package com.yahyaelomari.healthpack.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class IdentifiersTest {

    private final Identifiers identifiers = Identifiers.of(
            "José María", "Müller-Lang", "P-2026-000123", "jose.muller@example.com", "+33 6 12 34 56 78");

    @ParameterizedTest
    @ValueSource(
            strings = {
                "José María Müller-Lang",
                "Jose Maria Muller Lang",
                "JOSÉ MARÍA MÜLLER-LANG",
                "josé maría müller-lang",
                "Müller-Lang, José María",
                "José",
                "Maria",
                "MÜLLER",
                "Jose Lang",
                "José María\nMüller-Lang", // on two lines
                "José María Mül-\nler-Lang", // broken at the end of a line
                "José\u00a0María\u202fMüller-Lang", // with spaces that don't break
                "Jo\u00adsé Ma\u200bría Müller-Lang", // with characters that can't be seen
            })
    void theNameIsFoundHoweverItIsWritten(String name) {
        assertThat(identifiers.removeFrom("Seen today: " + name + ".")).isEqualTo("Seen today: [name].");
    }

    @Test
    void anAccentCanBeOneCharacterOrTwo() {
        String apart = Normalizer.normalize("José María Müller-Lang", Form.NFD);

        assertThat(identifiers.removeFrom("For " + apart)).isEqualTo("For [name]");
        // And what stays is written as before
        assertThat(identifiers.removeFrom("Température: élevée")).isEqualTo("Température: élevée");
    }

    @ParameterizedTest
    @CsvSource({
        "Art, Day, Arthritis since Monday",
        "Art, Day, Take it once a day",
        "Rose, Grant, The value rose again",
        "Ann, Lee, Annual check of the left knee",
        "Ian, Hand, Swollen handgrip",
    })
    void aWordThatOnlyLooksLikeTheNameStays(String firstName, String lastName, String text) {
        assertThat(Identifiers.of(firstName, lastName, "", "", "").removeFrom(text))
                .isEqualTo(text);
    }

    @Test
    void aNameNextToPunctuationIsStillAName() {
        assertThat(Identifiers.of("Art", "Day", "", "", "").removeFrom("(Art Day)/Art's knee; \"Day\""))
                .isEqualTo("([name])/[name]'s knee; \"[name]\"");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Mail jose.muller@example.com now      | Mail [email] now
            Mail JOSE.MULLER@EXAMPLE.COM now      | Mail [email] now
            Mail someone.else+x@mail.example.org  | Mail [email]
            Number P-2026-000123.                 | Number [patient number].
            Number p-2026-000123.                 | Number [patient number].
            Son of P-2025-000999                  | Son of [patient number]
            Call +33 6 12 34 56 78 today          | Call [phone] today
            Call 0033612345678 today              | Call [phone] today
            Call 06.12.34.56.78 today             | Call [phone] today
            Call 06 12 34 56 78 today             | Call [phone] today
            Call +1 (555) 010-9999 today          | Call [phone] today
            Tel: 555 010 9999                     | Tel: [phone]
            Born on 3 March 1961                  | Born on [birth date]
            Date of birth: 1961-03-03, male       | Date of birth: [birth date], male
            DOB 03/03/1961                        | DOB [birth date]
            born March 3rd, 1961                  | born [birth date]
            Address: 5 rue des Lilas, 75010 Paris | Address: [address]
            Lives at 221b Baker Street with a cat | Lives at [address] with a cat
            """)
    void otherIdentifiersAreFound(String text, String expected) {
        assertThat(identifiers.removeFrom(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Seen by Dr. Karim El Idrissi today | Seen by [name] today
            Dr Smith and Mrs. O'Neill agreed   | [name] and [name] agreed
            Prof. van der Meer                 | [name]
            Ordered by Karim Haddad            | Ordered by [name]
            Prescribed by: Anna-Lena de Vries  | Prescribed by: [name]
            """)
    void thePractitionerIsFoundByHowTheNameIsWritten(String text, String expected) {
        assertThat(identifiers.removeFrom(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Anna-Léna de Vries",
                "anna-lena de vries",
                "ANNA LENA DE VRIES",
                "De Vries, Anna-Lena",
                "de vries anna-lena",
                "Anna-Lena\nde Vries",
                "Anna-Lena de Vri-\nes",
                "Dr. Anna-Lena de Vries",
                "de Vries",
                "de vries",
                "Vries",
                "Lena",
            })
    void anotherPersonIsFoundLikeThePatient(String name) {
        Identifiers both = identifiers.and(List.of("Dr. Anna-Léna de Vries"));

        assertThat(both.removeFrom("Ask " + name + " before you change the dose"))
                .isEqualTo("Ask [name] before you change the dose");
        assertThat(both.removeFrom("Maria and " + name)).isEqualTo("[name] and [name]");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "Lena Moreau",
                "Dr Lena Moreau",
                "Dr. Lena Moreau",
                "Prof. Dr. Lena Moreau",
                "Moreau, Lena",
                "Lena Moreau, MD",
                " Lena  Moreau "
            })
    void theTitleIsNotPartOfTheName(String fullName) {
        Identifiers both = identifiers.and(List.of(fullName));

        assertThat(both.removeFrom("Moreau saw you twice, then lena moreau called"))
                .isEqualTo("[name] saw you twice, then [name] called");
        assertThat(both.removeFrom("Drew and the Dr")).isEqualTo("Drew and the Dr");
    }

    /** The two share a word, and it must not matter whose name is looked for first. */
    @Test
    void peopleWithTheSameFirstNameAreBothFound() {
        Identifiers patient = Identifiers.of("Lena", "Berg", "", "", "");

        assertThat(patient.and(List.of("Lena Moreau")).removeFrom("Lena berg met Lena moreau and lena Moreau"))
                .isEqualTo("[name] met [name] and [name]");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "Dr.", "Dr", ","})
    void aNameWithoutAnyWordChangesNothing(String fullName) {
        String text = "Dr. Haddad saw José. Vitamin K. twice a day, with a Dr";

        assertThat(identifiers.and(List.of(fullName)).removeFrom(text)).isEqualTo(identifiers.removeFrom(text));
        assertThat(identifiers.and(List.of()).removeFrom(text)).isEqualTo(identifiers.removeFrom(text));
    }

    @Test
    void anInitialAloneIsLeftWhereItIs() {
        Identifiers both = identifiers.and(List.of("K. Smith"));

        assertThat(both.removeFrom("K. Smith gave you vitamin K. Take it daily"))
                .isEqualTo("[name] gave you vitamin K. Take it daily");
    }

    /** What an answer needs must survive. */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "Potassium 4.1 mmol/L (3.5 - 5.1), measured 2026-01-12 09:30",
                "Ibuprofen 400 mg, 3 times a day for 10 days, 30 tablets",
                "MR of the left knee, MS excluded",
                "Blood pressure 120/80, pulse 72, LOINC 2823-3, ICD-10 E11.9",
                "Next visit on 3 March 2026",
                "With food, 2 litres of water",
            })
    void whatTheDocumentIsAboutStays(String text) {
        assertThat(identifiers.removeFrom(text)).isEqualTo(text);
    }

    @Test
    void theNullCharacterGoesBecauseItCanNotBeSaved() {
        assertThat(identifiers.removeFrom("a\u0000b")).isEqualTo("ab");
    }

    @Test
    void aPatientWithoutContactDetailsIsNoProblem() {
        Identifiers little = Identifiers.of("Li", "O", "", "", "");

        assertThat(little.removeFrom("Li O has 3 O and one li")).isEqualTo("[name] has 3 O and one li");
    }

    /** Text like this must not keep the service busy for minutes. */
    @ParameterizedTest
    @ValueSource(strings = {"A ", "1 ", "a.", "Dr ", "[name] ", "J-\n", "+1-", "a@a.", "Address: "})
    void aStrangeTextTakesNoLongerThanAnother(String part) {
        String text = part.repeat(20_000);

        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(10), () -> identifiers.removeFrom(text)))
                .isNotNull();
    }

    @Test
    void aStrangeNameDoesNotFillTheStack() {
        Identifiers both = identifiers.and(List.of("Dr ".repeat(20_000) + "Lena Moreau"));

        assertThat(both.removeFrom("Seen by Lena Moreau")).isEqualTo("Seen by [name]");
    }
}
