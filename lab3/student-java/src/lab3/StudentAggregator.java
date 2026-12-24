package lab3;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;

public class StudentAggregator implements Aggregator {
    private static final long ANSWER_RESERVE_NANOS = Duration.ofMillis(25).toNanos();

    private final AirlineClient client;
    private final ExecutorService pool;
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
    private final Map<String, Semaphore> limits = new HashMap<>();
    private final boolean measure;
    private final LongAdder workerNanos = new LongAdder();
    private int searches;

    public StudentAggregator(Kit kit) {
        client = kit.client();
        measure = kit.intOption("measure", 0) == 1;
        pool = Executors.newFixedThreadPool(kit.intOption("pool", 64));
        kit.limits().forEach((airline, limit) -> limits.put(airline, new Semaphore(limit, true)));
    }

    @Override
    public CompletableFuture<Answer> search(Search search) {
        searches++;
        Set<PriceKey> keys = SearchPricing.uniqueKeys(search);
        if (keys.isEmpty()) {
            return CompletableFuture.completedFuture(SearchPricing.buildAnswer(search, Map.of()));
        }

        SearchRun run = new SearchRun(search, keys.size());
        long delay = search.remainingNanos() - ANSWER_RESERVE_NANOS;
        ScheduledFuture<?> cutoff = timer.schedule(run::expire, delay, TimeUnit.NANOSECONDS);
        run.answer.whenComplete((answer, error) -> cutoff.cancel(false));
        for (PriceKey key : keys) {
            pool.execute(() -> run.fetch(key));
        }
        return run.answer;
    }

    private PriceResult requestPrice(Search search, PriceKey key) throws InterruptedException {
        Semaphore limit = limits.get(key.airline());
        for (int attempt = 0; attempt < 2; attempt++) {
            long remaining = search.remainingNanos() - ANSWER_RESERVE_NANOS;
            if (remaining <= 0 || !limit.tryAcquire(remaining, TimeUnit.NANOSECONDS)) {
                return PriceResult.TIMEOUT;
            }
            try {
                remaining = search.remainingNanos() - ANSWER_RESERVE_NANOS;
                if (remaining <= 0) {
                    return PriceResult.TIMEOUT;
                }
                PriceResult result = client.get(key, search.id(), Duration.ofNanos(remaining));
                if (result.kind() != PriceResult.Kind.ERR) {
                    return result;
                }
            } finally {
                limit.release();
            }
        }
        return PriceResult.ERR;
    }

    private final class SearchRun {
        private final Search search;
        private final CompletableFuture<Answer> answer = new CompletableFuture<>();
        private final Map<PriceKey, PriceResult> responses = new HashMap<>();
        private final Set<Thread> active = new HashSet<>();
        private int remaining;
        private boolean expired;

        SearchRun(Search search, int remaining) {
            this.search = search;
            this.remaining = remaining;
        }

        void fetch(PriceKey key) {
            synchronized (this) {
                if (expired) {
                    return;
                }
                active.add(Thread.currentThread());
            }

            long start = measure ? System.nanoTime() : 0;
            PriceResult result = PriceResult.TIMEOUT;
            try {
                result = requestPrice(search, key);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                if (measure) {
                    workerNanos.add(System.nanoTime() - start);
                }
                completed(key, result);
            }
        }

        private synchronized void completed(PriceKey key, PriceResult result) {
            if (result.ok()) {
                responses.put(key, result);
            }
            active.remove(Thread.currentThread());
            remaining--;
            if (remaining == 0 || (expired && active.isEmpty())) {
                answer.complete(SearchPricing.buildAnswer(search, responses));
            }
        }

        synchronized void expire() {
            if (remaining == 0) {
                return;
            }
            expired = true;
            active.forEach(Thread::interrupt);
            if (active.isEmpty()) {
                answer.complete(SearchPricing.buildAnswer(search, responses));
            }
        }
    }

    @Override
    public void close() {
        pool.close();
        timer.close();
        if (measure && searches > 0) {
            System.out.printf(Locale.ROOT, "worker_ms_per_search=%.3f%n", workerNanos.sum() / 1e6 / searches);
        }
    }
}
