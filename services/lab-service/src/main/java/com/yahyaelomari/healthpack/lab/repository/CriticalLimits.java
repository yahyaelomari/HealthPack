package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.domain.CriticalLimit;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CriticalLimits {

    private final JdbcClient jdbc;

    /** @param codes LOINC. Most tests have no critical limit, and some have one for each unit */
    public List<CriticalLimit> of(Collection<String> codes) {
        return jdbc.sql("SELECT code, unit, below, above FROM critical_limit WHERE code = ANY (:codes)")
                .param("codes", codes.toArray(String[]::new))
                .query(CriticalLimit.class)
                .list();
    }
}
