package lab3;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class AsyncAggregator implements Aggregator {
    private final AirlineClient client;
    private final boolean measure;
    private final long reserveNanos;
    private final ScheduledThreadPoolExecutor events = new ScheduledThreadPoolExecutor(1);
    private final Map<String, Airline> airlines = new HashMap<>();

    public AsyncAggregator(Kit kit) {
        client = kit.client();
        measure = kit.intOption("measure", 0) == 1;
        reserveNanos = Duration.ofMillis(kit.intOption("reserveMs", 35)).toNanos();
        events.setRemoveOnCancelPolicy(true);
        kit.limits().forEach((code, limit) -> airlines.put(code, new Airline(limit)));
    }

    @Override
    public CompletableFuture<Answer> search(Search search) {
        SearchRun run = new SearchRun(search);
        events.execute(run::start);
        return run.answer;
    }

    private record Request(SearchRun run, PriceKey key, int attempt) {}

    private final class Airline {
        private final Queue<Request> waiting = new ArrayDeque<>();
        private int available;
        private int queued;
        private int skipped;
        private int cancelled;

        Airline(int limit) {
            available = limit;
        }

        void enqueue(Request request) {
            if (measure && available == 0) {
                queued++;
            }
            waiting.add(request);
        }

        void dispatch() {
            while (available > 0 && !waiting.isEmpty()) {
                Request request = waiting.remove();
                SearchRun run = request.run();
                if (run.expired || run.timeLeft() <= 0) {
                    if (measure) {
                        skipped++;
                    }
                    continue;
                }

                PriceKey key = request.key();
                PriceCall call = client.getAsync(key, run.search.id());
                available--;
                run.active.put(key, call);
                call.future().whenCompleteAsync((result, error) -> completed(request, result), events);
            }
        }

        void completed(Request request, PriceResult result) {
            SearchRun run = request.run();
            PriceKey key = request.key();
            if (run.active.remove(key) == null) {
                dispatch();
                return;
            }
            available++;
            if (result != null && result.kind() == PriceResult.Kind.ERR
                    && request.attempt() == 1 && !run.expired && run.timeLeft() > 0) {
                enqueue(new Request(run, key, 2));
            } else {
                if (result != null && result.ok()) {
                    run.responses.put(key, result);
                }
                run.remaining--;
            }
            run.finishIfReady();
            dispatch();
        }
    }

    private final class SearchRun {
        private final Search search;
        private final CompletableFuture<Answer> answer = new CompletableFuture<>();
        private final Map<PriceKey, PriceCall> active = new HashMap<>();
        private final Map<PriceKey, PriceResult> responses = new HashMap<>();
        private ScheduledFuture<?> cutoff;
        private int remaining;
        private boolean expired;

        SearchRun(Search search) {
            this.search = search;
        }

        long timeLeft() {
            return search.remainingNanos() - reserveNanos;
        }

        void start() {
            Set<PriceKey> keys = SearchPricing.uniqueKeys(search);
            remaining = keys.size();
            cutoff = events.schedule(this::expire, timeLeft(), TimeUnit.NANOSECONDS);
            for (PriceKey key : keys) {
                Airline airline = airlines.get(key.airline());
                airline.enqueue(new Request(this, key, 1));
                airline.dispatch();
            }
            finishIfReady();
        }

        void expire() {
            expired = true;
            var iterator = active.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getValue().cancel()) {
                    Airline airline = airlines.get(entry.getKey().airline());
                    airline.available++;
                    if (measure) {
                        airline.cancelled++;
                    }
                    iterator.remove();
                }
            }
            finishIfReady();
        }

        void finishIfReady() {
            if (remaining == 0 || (expired && active.isEmpty())) {
                cutoff.cancel(false);
                answer.complete(SearchPricing.buildAnswer(search, responses));
            }
        }
    }

    @Override
    public void close() {
        events.close();
        if (measure) {
            airlines.forEach((code, airline) -> System.out.printf(
                    "%s queued=%d skipped=%d cancelled=%d%n",
                    code, airline.queued, airline.skipped, airline.cancelled));
        }
    }
}
