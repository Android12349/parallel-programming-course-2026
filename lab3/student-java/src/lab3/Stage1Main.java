package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

public class Stage1Main {
    record Query(int number, String originCode, String destinationCode, int origin, int destination, int day) {}

    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {
        Stage1Runner.Mode mode = Stage1Runner.Mode.SEQ;
        int threads = Runtime.getRuntime().availableProcessors();
        int threshold = Stage1Runner.DEFAULT_THRESHOLD;
        for (int i = 0; i < args.length; i += 2) {
            if (i + 1 == args.length) {
                throw new IllegalArgumentException("Missing value for " + args[i]);
            }
            String value = args[i + 1];
            switch (args[i]) {
                case "--mode" -> mode = switch (value) {
                    case "seq" -> Stage1Runner.Mode.SEQ;
                    case "static" -> Stage1Runner.Mode.STATIC;
                    case "forkjoin" -> Stage1Runner.Mode.FORK_JOIN;
                    default -> throw new IllegalArgumentException("Unknown mode: " + value);
                };
                case "--threads" -> threads = Integer.parseInt(value);
                case "--threshold" -> threshold = Integer.parseInt(value);
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }

        Path data = Path.of("data");
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));
        FlightIndex index = new FlightIndex(schedule);
        Stage1Search search = new Stage1Search(schedule, index);

        try (Stage1Runner runner = new Stage1Runner(search, mode, threads, threshold)) {
            for (Query query : readQueries(data.resolve("queries.txt"), schedule)) {
                long start = System.nanoTime();
                Stage1Search.Result result = runner.run(query.origin(), query.destination(), query.day());
                double elapsedMs = (System.nanoTime() - start) / 1000000.0;

                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n",
                        query.number(), query.originCode(), query.destinationCode(), query.day(),
                        result.count(), elapsedMs);
                for (Stage1Search.Route route : result.routes()) {
                    System.out.printf(Locale.ROOT, "  %d %d %s%n",
                            route.price(), route.duration(), route.flightIds());
                }
            }
        }
    }

    static List<Query> readQueries(Path file, Schedule schedule) throws IOException {
        List<Query> queries = new ArrayList<>();
        for (String line : Files.readAllLines(file)) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.strip().split("\\s+");
            int origin = schedule.airportId(fields[0]);
            int destination = schedule.airportId(fields[1]);
            int day = Integer.parseInt(fields[2]);
            queries.add(new Query(queries.size() + 1, fields[0], fields[1], origin, destination, day));
        }
        return queries;
    }
}
