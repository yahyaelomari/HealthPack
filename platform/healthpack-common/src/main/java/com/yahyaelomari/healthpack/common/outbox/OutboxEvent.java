package com.yahyaelomari.healthpack.common.outbox;

/** One waiting row. The position is the order the facts were stored in, and the order they are published in. */
record OutboxEvent(long position, String topic, String subject, String event) {}
