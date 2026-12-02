package lab3;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

public final class Stage1Benchmark {
    private static final int WARMUP = 3;
    private static final int SAMPLES = 5;
    private static final int HEAVY_QUERY = 6;

    private record Configuration(Stage1Runner.Mode mode, int threads, int threshold) {}

    private Stage1Benchmark() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            System.err.println("Usage: java -cp out lab3.Stage1Benchmark <schedule.bin> <queries.txt> <results>");
            System.exit(2);
        }
        Schedule schedule = Schedule.open(Path.of(args[0]));
        List<Stage1Search.Query> all = Stage1Main.readQueries(Path.of(args[1]), schedule);
        List<Stage1Search.Query> queries = List.of(query(all, 1), query(all, 2), query(all, HEAVY_QUERY), query(all, 11));
        Stage1Search.Query heavy = query(all, HEAVY_QUERY);
        Stage1Search search = new Stage1Search(new FlightIndex(schedule));
        int processors = Runtime.getRuntime().availableProcessors();
        int threshold = Stage1Runner.DEFAULT_THRESHOLD;

        Path results = Path.of(args[2]);
        Files.createDirectories(results);
        int firstFlights = search.firstFlights(heavy).size();
        Files.writeString(results.resolve("environment.txt"), """
                Java: %s (%s)
                OS: %s %s (%s)
                Logical CPUs available to JVM (P): %d
                Warmup rounds: %d
                Measured rounds: %d
                Threads in speedup sweep: %s
                ForkJoin threshold in speedup sweep: %d
                Q%d first flights: %d
                JVM options: %s
                """.formatted(System.getProperty("java.version"), System.getProperty("java.vendor"),
                System.getProperty("os.name"), System.getProperty("os.version"), System.getProperty("os.arch"),
                processors, WARMUP, SAMPLES, threadCounts(processors), threshold, HEAVY_QUERY, firstFlights,
                java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments()));

        Map<Integer, Stage1Runner.Run> reference = new HashMap<>();
        Configuration seq = new Configuration(Stage1Runner.Mode.SEQ, 1, 0);
        Configuration staticAtP = new Configuration(Stage1Runner.Mode.STATIC, processors, 0);
        Map<Integer, Long> staticTimesAtP = new HashMap<>();
        Map<Integer, Long> forkJoinTimesAtP = new HashMap<>();
        int bestHeavyThreshold = threshold;
        try (PrintWriter samples = new PrintWriter(Files.newBufferedWriter(results.resolve("samples.csv")));
             PrintWriter summary = new PrintWriter(Files.newBufferedWriter(results.resolve("timings.csv")))) {
            samples.println("series,query,mode,threads,threshold,sample,nanos");
            summary.println("series,query,mode,threads,threshold,median_ms,speedup");
            Map<Integer, Long> baseline = measure(search, seq, queries, "threads", reference, samples);
            summarize(summary, "threads", seq, baseline, baseline, queries);

            for (int threads : threadCounts(processors)) {
                for (Configuration configuration : List.of(
                        new Configuration(Stage1Runner.Mode.STATIC, threads, 0),
                        new Configuration(Stage1Runner.Mode.FORK_JOIN, threads, threshold))) {
                    Map<Integer, Long> times = measure(search, configuration, queries, "threads", reference, samples);
                    summarize(summary, "threads", configuration, times, baseline, queries);
                    if (threads == processors) {
                        if (configuration.mode() == Stage1Runner.Mode.STATIC) staticTimesAtP.putAll(times);
                        else forkJoinTimesAtP.putAll(times);
                    }
                }
            }

            for (int size : thresholds(firstFlights)) {
                Configuration configuration = new Configuration(Stage1Runner.Mode.FORK_JOIN, processors, size);
                Map<Integer, Long> times = measure(search, configuration, List.of(heavy), "threshold", reference, samples);
                summarize(summary, "threshold", configuration, times, baseline, List.of(heavy));
                if (times.get(HEAVY_QUERY) < forkJoinTimesAtP.get(HEAVY_QUERY)) {
                    forkJoinTimesAtP.put(HEAVY_QUERY, times.get(HEAVY_QUERY));
                    bestHeavyThreshold = size;
                }
            }
            if (samples.checkError() || summary.checkError()) throw new IllegalStateException("Cannot write benchmark CSVs");
        }

        Stage1Search.Query profiled = heavy;
        double bestForkJoinSpeedup = 1.0;
        for (Stage1Search.Query candidate : queries.subList(0, 3)) {
            double relative = (double) staticTimesAtP.get(candidate.number()) / forkJoinTimesAtP.get(candidate.number());
            if (relative > bestForkJoinSpeedup) {
                bestForkJoinSpeedup = relative;
                profiled = candidate;
            }
        }
        int profileThreshold = profiled.number() == HEAVY_QUERY ? bestHeavyThreshold : threshold;
        Configuration forkJoinAtP = new Configuration(Stage1Runner.Mode.FORK_JOIN, processors, profileThreshold);
        try (PrintWriter work = new PrintWriter(Files.newBufferedWriter(results.resolve("work.csv")))) {
            work.println("role,query,mode,threads,threshold,worker,routes,search_nanos");
            profile(search, staticAtP, profiled, "simple", reference, work);
            profile(search, forkJoinAtP, profiled, bestForkJoinSpeedup > 1.0 ? "fastest" : "comparison", reference, work);
            if (work.checkError()) throw new IllegalStateException("Cannot write workload CSV");
        }
    }

    private static List<Integer> threadCounts(int processors) {
        List<Integer> counts = new ArrayList<>();
        for (int i = 1; i < processors; i *= 2) counts.add(i);
        counts.add(processors);
        counts.add(2 * processors);
        return counts;
    }

    private static TreeSet<Integer> thresholds(int firstFlights) {
        TreeSet<Integer> sizes = new TreeSet<>(List.of(1, 2, 4, 8, 16));
        int fewTasks = Math.max(1, (firstFlights + 1) / 2);
        for (int size = 32; size < fewTasks; size *= 2) sizes.add(size);
        sizes.add(fewTasks);
        return sizes;
    }

    private static Stage1Search.Query query(List<Stage1Search.Query> all, int number) {
        return all.stream().filter(q -> q.number() == number).findFirst().orElseThrow();
    }

    private static Stage1Runner runner(Stage1Search search, Configuration configuration) {
        return new Stage1Runner(search, configuration.mode(), configuration.threads(),
                Math.max(1, configuration.threshold()));
    }

    private static Map<Integer, Long> measure(Stage1Search search, Configuration configuration,
                                               List<Stage1Search.Query> queries, String series,
                                               Map<Integer, Stage1Runner.Run> reference, PrintWriter samples) throws Exception {
        System.out.printf("%s: %s, threads=%d, threshold=%d%n", series,
                configuration.mode().argument(), configuration.threads(), configuration.threshold());
        long[][] nanos = new long[queries.size()][SAMPLES];
        try (Stage1Runner runner = runner(search, configuration)) {
            for (int round = -WARMUP; round < SAMPLES; round++) {
                for (int i = 0; i < queries.size(); i++) {
                    Stage1Search.Query query = queries.get(i);
                    Stage1Runner.Run run = runner.run(query, false);
                    verify(query, run, reference);
                    if (round < 0) continue;
                    nanos[i][round] = run.nanos();
                    samples.printf("%s,%d,%s,%d,%d,%d,%d%n", series, query.number(),
                            configuration.mode().argument(), configuration.threads(), configuration.threshold(),
                            round + 1, run.nanos());
                }
            }
        }
        Map<Integer, Long> medians = new HashMap<>();
        for (int i = 0; i < queries.size(); i++) {
            Arrays.sort(nanos[i]);
            medians.put(queries.get(i).number(), nanos[i][SAMPLES / 2]);
        }
        return medians;
    }

    private static void summarize(PrintWriter summary, String series, Configuration configuration,
                                  Map<Integer, Long> times, Map<Integer, Long> baseline,
                                  List<Stage1Search.Query> queries) {
        for (Stage1Search.Query query : queries) {
            long nanos = times.get(query.number());
            summary.printf(Locale.ROOT, "%s,%d,%s,%d,%d,%.6f,%.6f%n", series, query.number(),
                    configuration.mode().argument(), configuration.threads(), configuration.threshold(),
                    nanos / 1e6, (double) baseline.get(query.number()) / nanos);
        }
    }

    private static void profile(Stage1Search search, Configuration configuration, Stage1Search.Query query, String role,
                                Map<Integer, Stage1Runner.Run> reference, PrintWriter work) throws Exception {
        try (Stage1Runner runner = runner(search, configuration)) {
            for (int i = 0; i < WARMUP; i++) runner.run(query, false);
            Stage1Runner.Run run = runner.run(query, true);
            verify(query, run, reference);
            Stage1Runner.WorkerWork workerWork = run.work();
            if (Arrays.stream(workerWork.routes()).sum() != run.count()) {
                throw new IllegalStateException("Per-worker totals do not match Q" + query.number());
            }
            for (int worker = 0; worker < workerWork.routes().length; worker++) {
                work.printf("%s,%d,%s,%d,%d,%d,%d,%d%n", role, query.number(), configuration.mode().argument(),
                        configuration.threads(), configuration.threshold(), worker + 1,
                        workerWork.routes()[worker], workerWork.searchNanos()[worker]);
            }
        }
    }

    private static void verify(Stage1Search.Query query, Stage1Runner.Run run,
                               Map<Integer, Stage1Runner.Run> reference) {
        Stage1Runner.Run expected = reference.computeIfAbsent(query.number(), n -> run);
        if (run.count() != expected.count() || !run.top().equals(expected.top())) {
            throw new IllegalStateException("Benchmark result differs from sequential result for Q" + query.number());
        }
    }
}
