package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

public class Stage1Main {
    public static void main(String[] args) throws IOException, InterruptedException, ExecutionException {
        Stage1Runner.Mode mode = Stage1Runner.Mode.SEQ;
        int threads = Runtime.getRuntime().availableProcessors();
        int threshold = 2;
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
            int queryNumber = 0;
            for (String line : Files.readAllLines(data.resolve("queries.txt"))) {
                if (line.isBlank()) {
                    continue;
                }
                String[] query = line.strip().split("\\s+");
                int origin = schedule.airportId(query[0]);
                int destination = schedule.airportId(query[1]);
                int day = Integer.parseInt(query[2]);

                long start = System.nanoTime();
                Stage1Search.Result result = runner.run(origin, destination, day);
                double elapsedMs = (System.nanoTime() - start) / 1000000.0;

                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n",
                        ++queryNumber, query[0], query[1], day, result.count(), elapsedMs);
                for (Stage1Search.Route route : result.routes()) {
                    System.out.printf(Locale.ROOT, "  %d %d %s%n",
                            route.price(), route.duration(), route.flightIds());
                }
            }
        }
    }
}
