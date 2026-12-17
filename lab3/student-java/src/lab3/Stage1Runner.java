package lab3;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

final class Stage1Runner implements AutoCloseable {
    enum Mode {
        SEQ, STATIC
    }

    private final Stage1Search search;
    private final Mode mode;
    private final List<ExecutorService> workers = new ArrayList<>();

    Stage1Runner(Stage1Search search, Mode mode, int threads) {
        if (threads < 1) {
            throw new IllegalArgumentException("--threads must be at least 1");
        }
        this.search = search;
        this.mode = mode;
        if (mode == Mode.STATIC) {
            for (int i = 0; i < threads; i++) {
                workers.add(Executors.newSingleThreadExecutor());
            }
        }
    }

    Stage1Search.Result run(int origin, int destination, int day)
            throws InterruptedException, ExecutionException {
        if (mode == Mode.SEQ) {
            return search.search(origin, destination, day);
        }

        Stage1Search.FirstFlights first = search.firstFlights(origin, day);
        int size = first.size();
        int activeWorkers = Math.min(workers.size(), size);
        List<Future<Stage1Search.Result>> tasks = new ArrayList<>(activeWorkers);
        for (int i = 0; i < activeWorkers; i++) {
            int start = first.start() + (int) ((long) i * size / activeWorkers);
            int end = first.start() + (int) ((long) (i + 1) * size / activeWorkers);
            tasks.add(workers.get(i).submit(
                    () -> search.searchRange(origin, destination, first.ids(), start, end)));
        }

        List<Stage1Search.Result> parts = new ArrayList<>(activeWorkers);
        for (Future<Stage1Search.Result> task : tasks) {
            parts.add(task.get());
        }
        return Stage1Search.mergeResults(parts);
    }

    @Override
    public void close() {
        for (ExecutorService worker : workers) {
            worker.close();
        }
    }
}
