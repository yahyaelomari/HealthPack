package com.yahyaelomari.healthpack.billing.support;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** Lets several things begin at the same moment. */
public final class AtOnce {

    private AtOnce() {}

    /** @return for each what it answered, or the exception it ended with */
    @SafeVarargs
    public static List<Object> atOnce(Callable<Object>... things) throws Exception {
        CyclicBarrier start = new CyclicBarrier(things.length);
        List<Object> results = new ArrayList<>();
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Object>> running = Arrays.stream(things)
                    .map(thing -> threads.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return thing.call();
                    }))
                    .toList();
            for (Future<Object> one : running) {
                results.add(resultOf(one));
            }
        }
        return results;
    }

    private static Object resultOf(Future<Object> one) throws Exception {
        try {
            return one.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            return e.getCause();
        }
    }
}
