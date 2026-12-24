package com.yahyaelomari.healthpack.billing.api;

/** Limits of every list. */
final class Paging {

    /** Beyond this, the number of rows to skip doesn't fit into what the database driver takes. */
    static final int LAST_PAGE = 1_000_000;

    static final int MAX_SIZE = 100;

    private Paging() {}
}
