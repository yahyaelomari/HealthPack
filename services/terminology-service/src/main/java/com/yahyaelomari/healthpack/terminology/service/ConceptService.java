package com.yahyaelomari.healthpack.terminology.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.yahyaelomari.healthpack.terminology.domain.Category;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import com.yahyaelomari.healthpack.terminology.domain.SearchText;
import com.yahyaelomari.healthpack.terminology.repository.ConceptRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Looks in this copy's memory first, then in Redis, then in the database. */
@Service
@RequiredArgsConstructor
public class ConceptService {

    private final Cache<CodeRef, Concept> local;
    private final SharedConcepts shared;
    private final ConceptRepository concepts;

    /**
     * @return what is known, by code. An unknown code is not remembered: it can be one that is loaded a minute later,
     *     and looking for it in the database costs little
     */
    public Map<CodeRef, Concept> find(Collection<CodeRef> codes) {
        return local.getAll(new HashSet<>(codes), this::load);
    }

    public List<Concept> search(Category category, SearchText text, int limit) {
        return text.isTooShort() ? List.of() : concepts.search(category, text, limit);
    }

    private Map<CodeRef, Concept> load(Set<? extends CodeRef> codes) {
        Map<CodeRef, Concept> found = byCode(shared.find(List.copyOf(codes)));
        List<CodeRef> missing = codes.stream()
                .filter(code -> !found.containsKey(code))
                .map(CodeRef.class::cast)
                .toList();
        if (!missing.isEmpty()) {
            Map<CodeRef, Concept> read = byCode(concepts.find(missing));
            if (!read.isEmpty()) {
                shared.keep(read.values());
                found.putAll(read);
            }
        }
        return found;
    }

    private static Map<CodeRef, Concept> byCode(List<Concept> concepts) {
        Map<CodeRef, Concept> byCode = new HashMap<>();
        concepts.forEach(concept -> byCode.put(concept.ref(), concept));
        return byCode;
    }
}
