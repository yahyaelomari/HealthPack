package com.yahyaelomari.healthpack.terminology.domain;

/**
 * What a code means. A record and not a JPA entity: this service only reads, and the tables are filled by migrations
 * and by scripts/terminology-data.sh.
 *
 * @param active false when the code was withdrawn, so new records must not use it
 * @param unit the usual one, only for a measurement
 */
public record Concept(CodeSystem system, String code, Category category, String display, boolean active, String unit) {

    public CodeRef ref() {
        return new CodeRef(system, code);
    }
}
