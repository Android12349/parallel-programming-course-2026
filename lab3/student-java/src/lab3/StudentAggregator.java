package lab3;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class StudentAggregator implements Aggregator {
    private static final long ANSWER_RESERVE_NANOS = Duration.ofMillis(25).toNanos();

    private final AirlineClient client;
    private final ExecutorService pool;

    public StudentAggregator(Kit kit) {
        client = kit.client();
        pool = Executors.newFixedThreadPool(kit.intOption("pool", 64));
    }

    @Override
    public CompletableFuture<Answer> search(Search search) {
        Map<PriceKey, CompletableFuture<PriceResult>> pending = new HashMap<>();
        for (PriceKey key : SearchPricing.uniqueKeys(search)) {
            pending.put(key, CompletableFuture.supplyAsync(() -> requestPrice(search, key), pool));
        }

        return CompletableFuture.allOf(pending.values().toArray(CompletableFuture<?>[]::new))
                .thenApply(ignored -> {
                    Map<PriceKey, PriceResult> responses = new HashMap<>();
                    pending.forEach((key, future) -> responses.put(key, future.join()));
                    return SearchPricing.buildAnswer(search, responses);
                });
    }

    private PriceResult requestPrice(Search search, PriceKey key) {
        long remaining = search.remainingNanos() - ANSWER_RESERVE_NANOS;
        if (remaining <= 0) {
            return PriceResult.TIMEOUT;
        }

        try {
            return client.get(key, search.id(), Duration.ofNanos(remaining));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return PriceResult.TIMEOUT;
        }
    }

    @Override
    public void close() {
        pool.close();
    }
}
