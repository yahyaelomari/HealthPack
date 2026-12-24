package com.yahyaelomari.healthpack.terminology.repository;

import com.yahyaelomari.healthpack.terminology.domain.Category;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import com.yahyaelomari.healthpack.terminology.domain.SearchText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ConceptRepository {

    private final JdbcClient jdbc;

    /** One query, however many codes. Codes that don't exist are left out. */
    public List<Concept> find(Collection<CodeRef> codes) {
        return jdbc.sql("""
                        SELECT system, code, category, display, active, unit
                        FROM concept
                        JOIN unnest(:systems::varchar[], :codes::varchar[]) AS asked (system, code) USING (system, code)""")
                .param(
                        "systems",
                        codes.stream().map(code -> code.system().name()).toArray(String[]::new))
                .param("codes", codes.stream().map(CodeRef::code).toArray(String[]::new))
                .query(Concept.class)
                .list();
    }

    /**
     * Every word has to be somewhere in the text, or the code has to begin like this. Those codes come first, in their
     * own order. Then come texts that begin like this, and short ones before long ones. Trigram similarity would sort a
     * little better, but takes 0.4 seconds instead of 0.1 for a common word.
     */
    public List<Concept> search(Category category, SearchText text, int limit) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> values = new HashMap<>();
        for (String word : text.words()) {
            String name = "word" + conditions.size();
            conditions.add("lower(display) LIKE :" + name);
            values.put(name, "%" + literally(word) + "%");
        }
        // Only the names of parameters are put together here, never what was typed
        return jdbc.sql("""
                        SELECT system, code, category, display, active, unit
                        FROM concept
                        WHERE category = :category AND active AND (code LIKE :code OR ({every word}))
                        ORDER BY CASE WHEN code LIKE :code THEN code END,
                                 lower(display) LIKE :start DESC,
                                 length(display),
                                 code
                        LIMIT :limit""".replace("{every word}", String.join(" AND ", conditions)))
                .params(values)
                .param("category", category.name())
                .param("code", literally(text.asCode(category)) + "%")
                .param("start", literally(text.text()) + "%")
                .param("limit", limit)
                .query(Concept.class)
                .list();
    }

    /** In a LIKE, these characters stand for others. */
    private static String literally(String typed) {
        return typed.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
