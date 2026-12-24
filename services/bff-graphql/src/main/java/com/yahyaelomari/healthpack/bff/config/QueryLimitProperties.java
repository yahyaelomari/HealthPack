package com.yahyaelomari.healthpack.bff.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * @param maxDepth how many fields deep a query may go
 * @param maxComplexity how many points it may cost, see {@link QueryLimits}
 * @param maxRequestSize of the whole request, variables included
 */
@ConfigurationProperties("healthpack.graphql")
public record QueryLimitProperties(int maxDepth, int maxComplexity, DataSize maxRequestSize) {}
