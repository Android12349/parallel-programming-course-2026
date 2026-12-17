package lab3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;
import java.util.concurrent.RecursiveTask;

final class Stage1Runner implements AutoCloseable {
    static final int DEFAULT_THRESHOLD = 2;

    enum Mode {
        SEQ, STATIC, FORK_JOIN
    }

    private final Stage1Search search;
    private final Mode mode;
    private final int threshold;
    private final List<ExecutorService> workers = new ArrayList<>();
    private final ForkJoinPool forkJoinPool;

    Stage1Runner(Stage1Search search, Mode mode, int threads, int threshold) {
        if (threads < 1) {
            throw new IllegalArgumentException("--threads must be at least 1");
        }
        if (threshold < 1) {
            throw new IllegalArgumentException("--threshold must be at least 1");
        }
        this.search = search;
        this.mode = mode;
        this.threshold = threshold;
        forkJoinPool = mode == Mode.FORK_JOIN ? new ForkJoinPool(threads) : null;
        if (mode == Mode.STATIC) {
            for (int i = 0; i < threads; i++) {
                workers.add(Executors.newSingleThreadExecutor());
            }
        }
    }

    Stage1Search.Result run(int origin, int destination, int day)
            throws InterruptedException, ExecutionException {
        return run(origin, destination, day, null);
    }

    List<Long> profile(int origin, int destination, int day) throws InterruptedException, ExecutionException {
        ConcurrentHashMap<Thread, Long> work = new ConcurrentHashMap<>();
        run(origin, destination, day, work);
        return work.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> entry.getKey().threadId()))
                .map(entry -> entry.getValue())
                .toList();
    }

    private Stage1Search.Result run(int origin, int destination, int day, ConcurrentHashMap<Thread, Long> work)
            throws InterruptedException, ExecutionException {
        if (mode == Mode.SEQ) {
            return search.search(origin, destination, day);
        }

        Stage1Search.FirstFlights first = search.firstFlights(origin, day);
        if (mode == Mode.FORK_JOIN) {
            return forkJoinPool.invoke(new SearchTask(origin, destination, first.ids(), first.start(), first.end(), work));
        }

        return runStatic(origin, destination, first, work);
    }

    private Stage1Search.Result runStatic(int origin, int destination, Stage1Search.FirstFlights first,
            ConcurrentHashMap<Thread, Long> work)
            throws InterruptedException, ExecutionException {
        int size = first.size();
        int activeWorkers = Math.min(workers.size(), size);
        List<Future<Stage1Search.Result>> tasks = new ArrayList<>(activeWorkers);
        for (int i = 0; i < activeWorkers; i++) {
            int start = first.start() + (int) ((long) i * size / activeWorkers);
            int end = first.start() + (int) ((long) (i + 1) * size / activeWorkers);
            tasks.add(workers.get(i).submit(
                    () -> searchRange(origin, destination, first.ids(), start, end, work)));
        }

        List<Stage1Search.Result> parts = new ArrayList<>(activeWorkers);
        for (Future<Stage1Search.Result> task : tasks) {
            parts.add(task.get());
        }
        return Stage1Search.mergeResults(parts);
    }

    private Stage1Search.Result searchRange(int origin, int destination, int[] departures, int start, int end,
            ConcurrentHashMap<Thread, Long> work) {
        if (work == null) {
            return search.searchRange(origin, destination, departures, start, end);
        }

        long startTime = System.nanoTime();
        Stage1Search.Result result = search.searchRange(origin, destination, departures, start, end);
        if (end > start) {
            work.merge(Thread.currentThread(), System.nanoTime() - startTime, Long::sum);
        }
        return result;
    }

    private final class SearchTask extends RecursiveTask<Stage1Search.Result> {
        private final int origin;
        private final int destination;
        private final int[] departures;
        private final int start;
        private final int end;
        private final ConcurrentHashMap<Thread, Long> work;

        SearchTask(int origin, int destination, int[] departures, int start, int end,
                ConcurrentHashMap<Thread, Long> work) {
            this.origin = origin;
            this.destination = destination;
            this.departures = departures;
            this.start = start;
            this.end = end;
            this.work = work;
        }

        @Override
        protected Stage1Search.Result compute() {
            if (end - start <= threshold) {
                return searchRange(origin, destination, departures, start, end, work);
            }

            int middle = start + (end - start) / 2;
            SearchTask right = new SearchTask(origin, destination, departures, middle, end, work);
            right.fork();
            Stage1Search.Result left = new SearchTask(origin, destination, departures, start, middle, work).compute();
            return Stage1Search.mergeResults(List.of(left, right.join()));
        }
    }

    @Override
    public void close() {
        for (ExecutorService worker : workers) {
            worker.close();
        }
        if (forkJoinPool != null) {
            forkJoinPool.close();
        }
    }
}
