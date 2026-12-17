package lab3;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;

public final class Stage1Benchmark {
    private static final int WARMUP = 3;
    private static final int SAMPLES = 5;
    private static final int THRESHOLD_QUERY = 6;

    private record Configuration(Stage1Runner.Mode mode, int threads, int threshold) {
        String label() {
            return mode == Stage1Runner.Mode.FORK_JOIN ? "forkjoin" : mode.name().toLowerCase(Locale.ROOT);
        }

        Stage1Runner createRunner(Stage1Search search) {
            return new Stage1Runner(search, mode, threads, Math.max(1, threshold));
        }
    }

    private record Timing(String series, int query, Configuration configuration, long medianNanos) {}

    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {
        Path data = Path.of("data");
        Path results = Path.of("student-java", "results");
        Files.createDirectories(results);

        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));
        Stage1Search search = new Stage1Search(schedule, new FlightIndex(schedule));
        List<Stage1Main.Query> all = Stage1Main.readQueries(data.resolve("queries.txt"), schedule);
        Stage1Main.Query thresholdQuery = all.get(THRESHOLD_QUERY - 1);
        List<Stage1Main.Query> queries = List.of(all.get(0), all.get(1), thresholdQuery, all.get(10));
        int processors = Runtime.getRuntime().availableProcessors();
        int firstFlights = search.firstFlights(thresholdQuery.origin(), thresholdQuery.day()).size();
        List<Integer> threads = threadCounts(processors);
        List<Integer> thresholds = thresholdValues(firstFlights);
        int defaultThreshold = Stage1Runner.DEFAULT_THRESHOLD;

        System.out.println("P = " + processors);
        Map<Integer, Stage1Search.Result> reference = new HashMap<>();
        List<Timing> timings = new ArrayList<>();
        Configuration sequential = new Configuration(Stage1Runner.Mode.SEQ, 1, 0);
        timings.addAll(measure(search, sequential, queries, "threads", reference));
        for (int count : threads) {
            Configuration staticMode = new Configuration(Stage1Runner.Mode.STATIC, count, 0);
            Configuration forkJoin = new Configuration(Stage1Runner.Mode.FORK_JOIN, count, defaultThreshold);
            timings.addAll(measure(search, staticMode, queries, "threads", reference));
            timings.addAll(measure(search, forkJoin, queries, "threads", reference));
        }
        for (int threshold : thresholds) {
            Configuration forkJoin = new Configuration(Stage1Runner.Mode.FORK_JOIN, processors, threshold);
            timings.addAll(measure(search, forkJoin, List.of(thresholdQuery), "threshold", reference));
        }

        writeTimings(results.resolve("timings.csv"), timings);
        writeProfiles(results.resolve("workers.csv"), search, thresholdQuery, processors, timings);
    }

    private static List<Integer> threadCounts(int processors) {
        List<Integer> counts = new ArrayList<>();
        for (int count = 1; count < processors; count *= 2) {
            counts.add(count);
        }
        counts.add(processors);
        counts.add(2 * processors);
        return counts;
    }

    private static List<Integer> thresholdValues(int firstFlights) {
        int twoTasks = Math.max(1, (firstFlights + 1) / 2);
        return List.copyOf(new TreeSet<>(List.of(1, 2, 4, 8, 16, 32, twoTasks)));
    }

    private static List<Timing> measure(Stage1Search search, Configuration configuration,
            List<Stage1Main.Query> queries, String series, Map<Integer, Stage1Search.Result> reference)
            throws InterruptedException, ExecutionException {
        System.out.printf("%s: %s, threads=%d, threshold=%d%n",
                series, configuration.label(), configuration.threads(), configuration.threshold());
        long[][] nanos = new long[queries.size()][SAMPLES];
        try (Stage1Runner runner = configuration.createRunner(search)) {
            for (int round = -WARMUP; round < SAMPLES; round++) {
                for (int i = 0; i < queries.size(); i++) {
                    Stage1Main.Query query = queries.get(i);
                    long start = System.nanoTime();
                    Stage1Search.Result result = runner.run(query.origin(), query.destination(), query.day());
                    long elapsed = System.nanoTime() - start;
                    verify(query, result, reference);
                    if (round >= 0) {
                        nanos[i][round] = elapsed;
                    }
                }
            }
        }

        List<Timing> timings = new ArrayList<>();
        for (int i = 0; i < queries.size(); i++) {
            Arrays.sort(nanos[i]);
            timings.add(new Timing(series, queries.get(i).number(), configuration, nanos[i][SAMPLES / 2]));
        }
        return timings;
    }

    private static void writeTimings(Path file, List<Timing> timings) throws IOException {
        Map<Integer, Long> sequential = new HashMap<>();
        for (Timing timing : timings) {
            if (timing.configuration().mode() == Stage1Runner.Mode.SEQ) {
                sequential.put(timing.query(), timing.medianNanos());
            }
        }

        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            out.println("series,query,mode,threads,threshold,median_ms,speedup");
            for (Timing timing : timings) {
                Configuration c = timing.configuration();
                double speedup = (double) sequential.get(timing.query()) / timing.medianNanos();
                out.printf(Locale.ROOT, "%s,%d,%s,%d,%d,%.6f,%.6f%n", timing.series(), timing.query(),
                        c.label(), c.threads(), c.threshold(), timing.medianNanos() / 1e6, speedup);
            }
            if (out.checkError()) {
                throw new IOException("Cannot write " + file);
            }
        }
    }

    private static void writeProfiles(Path file, Stage1Search search, Stage1Main.Query query,
            int processors, List<Timing> timings)
            throws IOException, InterruptedException, ExecutionException {
        Configuration staticMode = new Configuration(Stage1Runner.Mode.STATIC, processors, 0);
        Configuration forkJoin = timings.stream()
                .filter(row -> row.query() == query.number()
                        && row.configuration().mode() == Stage1Runner.Mode.FORK_JOIN
                        && row.configuration().threads() == processors)
                .min(Comparator.comparingLong(Timing::medianNanos))
                .orElseThrow().configuration();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(file))) {
            out.println("query,mode,threshold,worker,search_ms");
            writeProfile(out, search, query, staticMode);
            writeProfile(out, search, query, forkJoin);
            if (out.checkError()) {
                throw new IOException("Cannot write " + file);
            }
        }
    }

    private static void writeProfile(PrintWriter out, Stage1Search search, Stage1Main.Query query,
            Configuration configuration)
            throws InterruptedException, ExecutionException {
        try (Stage1Runner runner = configuration.createRunner(search)) {
            for (int round = 0; round < WARMUP; round++) {
                runner.run(query.origin(), query.destination(), query.day());
            }
            List<Long> times = runner.profile(query.origin(), query.destination(), query.day());
            for (int worker = 0; worker < Math.max(configuration.threads(), times.size()); worker++) {
                long nanos = worker < times.size() ? times.get(worker) : 0;
                out.printf(Locale.ROOT, "%d,%s,%d,%d,%.6f%n", query.number(),
                        configuration.label(), configuration.threshold(), worker + 1, nanos / 1e6);
            }
        }
    }

    private static void verify(Stage1Main.Query query, Stage1Search.Result result,
            Map<Integer, Stage1Search.Result> reference) {
        Stage1Search.Result expected = reference.putIfAbsent(query.number(), result);
        if (expected != null && !expected.equals(result)) {
            throw new IllegalStateException("Result differs from sequential search for Q" + query.number());
        }
    }
}
