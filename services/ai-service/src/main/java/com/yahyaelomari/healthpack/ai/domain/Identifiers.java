package com.yahyaelomari.healthpack.ai.domain;

import java.text.Normalizer;
import java.text.Normalizer.Form;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What tells who a patient is, and how to take it out of a text before the text leaves for Voyage or Claude. A fixed word
 * such as {@code [name]} comes in its place, so that the text still makes sense.
 *
 * <p>The patient's name, number, email and phone are known, and so are the names that document-service gives with a
 * document. They are looked for. Everything else, such as a date of birth, is recognised by how it is written.
 * docs/ai-assistant.md says what this can miss.
 *
 * <p>All patterns are for a text where an accent is a character of its own, after its letter. So "José" is found with and
 * without the accent.
 */
public final class Identifiers {

    /** No letter or digit in front and behind, so that "Art" isn't found in "Arthritis". */
    private static final String START = "(?<![\\p{L}\\p{M}\\p{N}])";

    private static final String END = "(?![\\p{L}\\p{M}\\p{N}])";

    /** Between two words of a name, also when the second one is on the next line. */
    private static final String GAP = "[\\s\\p{Z}\\p{Pd},]{1,4}";

    /** What people put between the digits of a phone number. */
    private static final String PAUSE = "[\\h()./-]{0,3}";

    /** Letters that don't come apart into a letter and an accent. */
    private static final Map<String, String> SPELLINGS = Map.of(
            "o",
            "[oø]",
            "ø",
            "[oø]",
            "l",
            "[lł]",
            "ł",
            "[lł]",
            "d",
            "[dđ]",
            "đ",
            "[dđ]",
            "i",
            "[iı]",
            "ı",
            "[iı]",
            "ß",
            "(?:ß|ss)");

    /** They can't be seen, but would hide a name. The null character can't be saved either. */
    private static final Pattern INVISIBLE = Pattern.compile("[\\x00\\u00AD\\u200B\\u2060\\uFEFF]");

    private static final Pattern ACCENTS = Pattern.compile("\\p{M}");
    private static final Pattern NOT_A_DIGIT = Pattern.compile("\\D");
    private static final Pattern BETWEEN_NAMES = Pattern.compile("[\\s\\p{Pd}]+");
    private static final Pattern BETWEEN_PARTS = Pattern.compile("[\\s\\p{Z},]+");

    /** MR and MS in capitals are missing: they are also a scan and an illness. */
    private static final String TITLES = "(?:Dr|DR|Prof|PROF|Doctor|Professor|Mr|Mrs|Ms|Miss)";

    /** With ++, because Java's + goes one call deeper for each repetition, and thousands of them fill the stack. */
    private static final Pattern TITLES_IN_FRONT = Pattern.compile("^(?:" + TITLES + "(?:\\.\\s*|\\s+|$))++");

    private static final String NAME = "[name]";
    private static final String PHONE = "[phone]";

    /** Fewer digits than this could be any number. */
    private static final int SHORTEST_PHONE = 7;

    /** The end of a number is the same with and without the code of the country. */
    private static final int SAME_IN_EVERY_COUNTRY = 9;

    private static final List<Rule> WRITTEN_LIKE_AN_IDENTIFIER = generalRules();
    /** With ++ for the same reason as TITLES_IN_FRONT. */
    private static final Rule SEVERAL_IN_A_ROW = new Rule("\\[name](?:[\\h\\p{Pd},]{1,3}\\[name])++", NAME);

    private final List<Rule> others;
    private final Set<String> names;
    private final Set<String> words;
    private final List<Rule> rules;

    /**
     * @param others what isn't a name, or is one only because of the words around it
     * @param names patterns for names of several words
     * @param words patterns for the single words of all names
     */
    private Identifiers(List<Rule> others, Set<String> names, Set<String> words) {
        this.others = others;
        this.names = names;
        this.words = words;
        List<Rule> all = new ArrayList<>(others);
        // The longer ones first, and single words last. Otherwise a part goes, and the rest isn't recognised any more
        names.stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .forEach(name -> all.add(anyCase(name, NAME)));
        // A single one only with a capital letter. Many names are words too: "once a day" must survive a Ms Day
        words.forEach(word -> all.add(new Rule(START + "(?=[\\p{Lu}\\p{Lo}])(?iu:" + word + ")" + END, NAME)));
        all.add(SEVERAL_IN_A_ROW);
        this.rules = List.copyOf(all);
    }

    /** What is known about a patient. Each may be empty. */
    public static Identifiers of(String firstName, String lastName, String patientNumber, String email, String phone) {
        List<Rule> others = new ArrayList<>();
        // An email often has the name in it, so it goes first
        if (!email.isBlank()) {
            others.add(anyCase(spelled(email), "[email]"));
        }
        if (!patientNumber.isBlank()) {
            others.add(anyCase(spelled(patientNumber), "[patient number]"));
        }
        others.addAll(WRITTEN_LIKE_AN_IDENTIFIER);
        others.addAll(phoneRules(NOT_A_DIGIT.matcher(phone).replaceAll("")));
        return new Identifiers(
                List.copyOf(others),
                wholeNames(firstName, lastName).collect(Collectors.toSet()),
                singleWords(firstName + " " + lastName).collect(Collectors.toSet()));
    }

    /**
     * The same, and other people's names too.
     *
     * @param fullNames such as "Dr Lena Moreau". The title isn't part of the name
     */
    public Identifiers and(List<String> fullNames) {
        Set<String> allNames = new HashSet<>(names);
        Set<String> allWords = new HashSet<>(words);
        for (String fullName : fullNames) {
            List<String> parts = BETWEEN_PARTS
                    .splitAsStream(TITLES_IN_FRONT.matcher(fullName.strip()).replaceFirst(""))
                    .filter(part -> !part.isEmpty())
                    .toList();
            // Nobody says where the last name begins, so it is looked for from every word on
            for (int last = 0; last < parts.size(); last++) {
                wholeNames(
                                String.join(" ", parts.subList(0, last)),
                                String.join(" ", parts.subList(last, parts.size())))
                        .forEach(allNames::add);
            }
            singleWords(String.join(" ", parts)).forEach(allWords::add);
        }
        return new Identifiers(others, allNames, allWords);
    }

    public String removeFrom(String text) {
        String cleaned = Normalizer.normalize(INVISIBLE.matcher(text).replaceAll(""), Form.NFD);
        for (Rule rule : rules) {
            cleaned = rule.applyTo(cleaned);
        }
        return Normalizer.normalize(cleaned, Form.NFC);
    }

    /** Both ways round, and the first or last name alone if it has several words. */
    private static Stream<String> wholeNames(String firstName, String lastName) {
        return Stream.of(firstName + " " + lastName, lastName + " " + firstName, firstName, lastName)
                .map(String::strip)
                .filter(name -> BETWEEN_NAMES.split(name).length > 1)
                .map(Identifiers::spelled);
    }

    /** Without initials: a "K." alone can be anything. */
    private static Stream<String> singleWords(String name) {
        return BETWEEN_NAMES
                .splitAsStream(name)
                .filter(word -> word.codePoints().filter(Character::isLetter).count() > 1)
                .map(Identifiers::spelled);
    }

    private static List<Rule> phoneRules(String digits) {
        if (digits.length() < SHORTEST_PHONE) {
            return List.of();
        }
        String end = digits.substring(Math.max(0, digits.length() - SAME_IN_EVERY_COUNTRY));
        String anyWay = Stream.of(end.split("")).collect(Collectors.joining(PAUSE));
        return List.of(new Rule(START + "[+(]{0,2}(?:\\d" + PAUSE + "){0,6}" + anyWay + "(?!\\d)", PHONE));
    }

    private static Rule anyCase(String pattern, String replacement) {
        return new Rule(START + "(?iu:" + pattern + ")" + END, replacement);
    }

    /** The ways to write a name or an address: with or without accents, and broken at the end of a line. */
    private static String spelled(String text) {
        String plain = ACCENTS.matcher(Normalizer.normalize(text, Form.NFD)).replaceAll("");
        StringBuilder pattern = new StringBuilder();
        plain.codePoints().forEach(character -> {
            String letter = Character.toString(character);
            if (Character.isLetterOrDigit(character)) {
                pattern.append(pattern.isEmpty() ? "" : "(?:\\p{Pd}?\\R)?")
                        .append(SPELLINGS.getOrDefault(letter.toLowerCase(Locale.ROOT), Pattern.quote(letter)))
                        .append("\\p{M}*+");
            } else if (Character.isWhitespace(character)
                    || Character.getType(character) == Character.DASH_PUNCTUATION) {
                pattern.append(GAP);
            } else if (letter.equals("'") || letter.equals("’")) {
                pattern.append("['’‘`´]?");
            } else {
                pattern.append(Pattern.quote(letter));
            }
        });
        return pattern.toString();
    }

    private static List<Rule> generalRules() {
        String word = "(?:\\p{Lu}\\.|\\p{Lu}[\\p{L}\\p{M}'’-]+)";
        String particles = "(?:(?:van|von|der|den|de|del|della|di|da|dos|la|le|el|al|bin|ibn|ben|ter|zu)\\h+){0,3}";
        String moreWords = "(?:\\h+" + particles + word + ")";
        String number = "\\d(?:" + PAUSE + "\\d){5,14}(?!\\d)";
        String birth = "((?iu:date of birth|birth ?date|born(?: on)?|DOB)[:\\s]{1,5})";
        String day = "\\d{1,2}(?:st|nd|rd|th)?";
        String month = "\\p{L}[\\p{L}\\p{M}]{2,11}\\.?";

        return List.of(
                new Rule(
                        "[\\p{L}\\p{M}\\p{N}._%+-]{1,64}@(?:[\\p{L}\\p{M}\\p{N}-]{1,63}\\.){1,5}[\\p{L}\\p{M}]{2,24}",
                        "[email]"),
                // As patient-service makes them, because a document can name another patient
                new Rule(START + "P-\\d{4}-\\d{6}" + END, "[patient number]"),
                // Only with such a word in front. Any other date says when something happened, and an answer needs it
                new Rule(birth + "\\d{4}-\\d{1,2}-\\d{1,2}", "$1[birth date]"),
                new Rule(birth + "\\d{1,2}[./-]\\d{1,2}[./-]\\d{2,4}", "$1[birth date]"),
                new Rule(birth + day + "\\h+" + month + ",?\\h+\\d{4}", "$1[birth date]"),
                new Rule(birth + month + "\\h+" + day + ",?\\h+\\d{4}", "$1[birth date]"),
                new Rule(START + "\\+" + number, PHONE),
                new Rule(START + "((?iu:phone|telephone|tel|mobile|fax)[.:]?\\h{1,3})\\(?" + number, "$1" + PHONE),
                new Rule("(?m)^(\\h*(?iu:home |postal )?(?iu:address)[:\\h]{1,3})\\S.*$", "$1[address]"),
                new Rule(
                        START + "\\d{1,5}[a-zA-Z]?\\h+(?:\\p{Lu}[\\p{L}\\p{M}'’-]*\\h+){1,4}"
                                + "(?:Street|St|Road|Rd|Avenue|Ave|Lane|Boulevard|Blvd|Drive|Court|Square)" + END,
                        "[address]"),
                new Rule(START + TITLES + "\\.?\\s{1,3}" + particles + word + moreWords + "{0,3}", NAME),
                // The lines of our own documents, for a practitioner without a title
                new Rule(
                        "(?m)^(\\h*(?:Patient|Practitioner|Physician|With|(?:Ordered|Prescribed|Reported|Seen|Signed) by)"
                                + "\\h*:?\\h+)" + word + moreWords + "{1,4}\\h*$",
                        "$1" + NAME));
    }

    private record Rule(Pattern pattern, String replacement) {

        /** @param replacement can hold the first group of the pattern, as $1 */
        private Rule(String pattern, String replacement) {
            this(Pattern.compile(pattern), replacement);
        }

        private String applyTo(String text) {
            return pattern.matcher(text).replaceAll(replacement);
        }
    }
}
