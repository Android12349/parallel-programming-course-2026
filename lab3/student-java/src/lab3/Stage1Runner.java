package lab3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.Future;
import java.util.concurrent.RecursiveTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class Stage1Runner implements AutoCloseable {
    enum Mode {
        SEQ, STATIC, FORK_JOIN;

        static Mode parse(String value) {
            return switch (value) {
                case "seq" -> SEQ;
                case "static" -> STATIC;
                case "forkjoin" -> FORK_JOIN;
                default -> throw new IllegalArgumentException("Unknown mode: " + value);
            };
        }

        String argument() {
            return this == FORK_JOIN ? "forkjoin" : name().toLowerCase(Locale.ROOT);
        }
    }

    record WorkerWork(long[] routes, long[] searchNanos) {
        WorkerWork(int workers) {
            this(new long[workers], new long[workers]);
        }
    }

    record Run(long count, List<Stage1Search.Route> top, long nanos, WorkerWork work) {}

    static final int DEFAULT_THRESHOLD = 16;
    private final Stage1Search search;
    private final Mode mode;
    private final int threads;
    private final int threshold;
    private final List<ExecutorService> staticWorkers = new ArrayList<>();
    private final ForkJoinPool forkJoin;

    Stage1Runner(Stage1Search search, Mode mode, int threads, int threshold) {
        if (threads < 1 || threshold < 1) throw new IllegalArgumentException("Threads and threshold must be positive");
        this.search = search;
        this.mode = mode;
        this.threads = threads;
        this.threshold = threshold;
        if (mode == Mode.STATIC) {
            for (int worker = 0; worker < threads; worker++) {
                String name = "stage1-static-" + (worker + 1);
                staticWorkers.add(Executors.newSingleThreadExecutor(Thread.ofPlatform().name(name).factory()));
            }
        }
        if (mode == Mode.FORK_JOIN) {
            AtomicInteger nextWorker = new AtomicInteger();
            forkJoin = new ForkJoinPool(threads, pool -> new Worker(pool, nextWorker.getAndIncrement()),
                    null, false, threads, threads, 1, pool -> true, 60, TimeUnit.SECONDS);
        } else {
            forkJoin = null;
        }
    }

    Run run(Stage1Search.Query query, boolean profile) throws InterruptedException, ExecutionException {
        long start = System.nanoTime();
        Stage1Search.FirstFlights first = search.firstFlights(query);
        WorkerWork work = profile ? new WorkerWork(mode == Mode.SEQ ? 1 : threads) : null;
        Stage1Search.Result result = switch (mode) {
            case SEQ -> range(query, first, first.start(), first.end(), work, 0);
            case STATIC -> runStatic(query, first, work);
            case FORK_JOIN -> forkJoin.invoke(new SearchTask(query, first, first.start(), first.end(), work));
        };
        List<Stage1Search.Route> top = result.sortedTop();
        return new Run(result.count(), top, System.nanoTime() - start, work);
    }

    private Stage1Search.Result range(Stage1Search.Query query, Stage1Search.FirstFlights first,
                                      int start, int end, WorkerWork work, int worker) {
        long startTime = work == null ? 0 : System.nanoTime();
        Stage1Search.Result result = search.searchRange(query, first, start, end);
        if (work != null) {
            work.searchNanos()[worker] += System.nanoTime() - startTime;
            work.routes()[worker] += result.count();
        }
        return result;
    }

    private Stage1Search.Result runStatic(Stage1Search.Query query, Stage1Search.FirstFlights first, WorkerWork work)
            throws InterruptedException, ExecutionException {
        int activeWorkers = Math.min(threads, first.size());
        List<Future<Stage1Search.Result>> tasks = new ArrayList<>(activeWorkers);
        for (int i = 0; i < activeWorkers; i++) {
            int worker = i;
            int start = first.start() + (int) ((long) i * first.size() / activeWorkers);
            int end = first.start() + (int) ((long) (i + 1) * first.size() / activeWorkers);
            tasks.add(staticWorkers.get(worker).submit(() -> range(query, first, start, end, work, worker)));
        }
        Stage1Search.Result result = new Stage1Search.Result();
        for (Future<Stage1Search.Result> task : tasks) result.merge(task.get());
        return result;
    }

    private static final class Worker extends ForkJoinWorkerThread {
        final int number;

        Worker(ForkJoinPool pool, int number) {
            super(pool);
            this.number = number;
        }
    }

    private final class SearchTask extends RecursiveTask<Stage1Search.Result> {
        private final Stage1Search.Query query;
        private final Stage1Search.FirstFlights first;
        private final int start;
        private final int end;
        private final WorkerWork work;

        SearchTask(Stage1Search.Query query, Stage1Search.FirstFlights first, int start, int end, WorkerWork work) {
            this.query = query;
            this.first = first;
            this.start = start;
            this.end = end;
            this.work = work;
        }

        @Override
        protected Stage1Search.Result compute() {
            if (end - start <= threshold) {
                int worker = work == null ? 0 : ((Worker) Thread.currentThread()).number;
                return range(query, first, start, end, work, worker);
            }
            int middle = start + (end - start) / 2;
            SearchTask right = new SearchTask(query, first, middle, end, work);
            right.fork();
            Stage1Search.Result left = new SearchTask(query, first, start, middle, work).compute();
            left.merge(right.join());
            return left;
        }
    }

    @Override
    public void close() {
        for (ExecutorService worker : staticWorkers) worker.close();
        if (forkJoin != null) forkJoin.close();
    }
}
