package com.yahyaelomari.healthpack.terminology.repository;

import com.yahyaelomari.healthpack.terminology.domain.Interaction;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class InteractionRepository {

    private final JdbcClient jdbc;

    /**
     * Compares every drug with every other one. An interaction belongs to ingredients, and a drug can have several, so
     * two drugs can have several interactions too.
     *
     * @param drugs RxNorm codes of drugs or ingredients
     * @return the worst first
     */
    public List<Interaction> among(Collection<String> drugs) {
        return jdbc.sql("""
                        WITH part AS (
                            SELECT drug, ingredient FROM drug_ingredient WHERE drug = ANY (:drugs)
                            UNION
                            SELECT code, code FROM concept
                            WHERE system = 'RXNORM' AND category = 'INGREDIENT' AND code = ANY (:drugs)
                        )
                        SELECT a.drug AS drug_a, b.drug AS drug_b,
                               name_a.display AS ingredient_a, name_b.display AS ingredient_b,
                               interaction.severity, interaction.effect
                        FROM drug_interaction interaction
                        JOIN part a ON a.ingredient = interaction.ingredient_a
                        JOIN part b ON b.ingredient = interaction.ingredient_b
                        JOIN concept name_a ON name_a.system = 'RXNORM' AND name_a.code = a.ingredient
                        JOIN concept name_b ON name_b.system = 'RXNORM' AND name_b.code = b.ingredient
                        WHERE a.drug <> b.drug
                        ORDER BY array_position(ARRAY ['CONTRAINDICATED', 'MAJOR', 'MODERATE'], interaction.severity::text),
                                 name_a.display, name_b.display, a.drug, b.drug""")
                .param("drugs", drugs.toArray(String[]::new))
                .query(Interaction.class)
                .list();
    }
}
