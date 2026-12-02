package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class Stage1Main {
    private Stage1Main() {}

    public static void main(String[] args) throws Exception {
        if (args.length < 2 || args.length % 2 != 0) {
            System.err.println("Usage: java -cp out lab3.Stage1Main <schedule.bin> <queries.txt>"
                    + " [--mode seq|static|forkjoin] [--threads N] [--threshold N]");
            System.exit(2);
        }
        Stage1Runner.Mode mode = Stage1Runner.Mode.SEQ;
        int threads = Runtime.getRuntime().availableProcessors();
        int threshold = Stage1Runner.DEFAULT_THRESHOLD;
        for (int i = 2; i < args.length; i += 2) {
            switch (args[i]) {
                case "--mode" -> mode = Stage1Runner.Mode.parse(args[i + 1]);
                case "--threads" -> threads = Integer.parseInt(args[i + 1]);
                case "--threshold" -> threshold = Integer.parseInt(args[i + 1]);
                default -> throw new IllegalArgumentException("Unknown option: " + args[i]);
            }
        }

        Schedule schedule = Schedule.open(Path.of(args[0]));
        List<Stage1Search.Query> queries = readQueries(Path.of(args[1]), schedule);
        Stage1Search search = new Stage1Search(new FlightIndex(schedule));
        try (Stage1Runner runner = new Stage1Runner(search, mode, threads, threshold)) {
            for (Stage1Search.Query query : queries) {
                Stage1Runner.Run run = runner.run(query, false);
                System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n",
                        query.number(), query.fromCode(), query.toCode(), query.day(), run.count(), run.nanos() / 1e6);
                for (Stage1Search.Route route : run.top()) {
                    System.out.printf("  %d %d %s%n", route.price(), route.duration(), route.flightIds());
                }
            }
        }
    }

    static List<Stage1Search.Query> readQueries(Path path, Schedule schedule) throws IOException {
        List<Stage1Search.Query> queries = new ArrayList<>();
        for (String line : Files.readAllLines(path)) {
            if (line.isBlank()) continue;
            String[] fields = line.strip().split("\\s+");
            if (fields.length != 3) throw new IllegalArgumentException("Invalid query: " + line);
            int from = schedule.airportId(fields[0]);
            int to = schedule.airportId(fields[1]);
            int day = Integer.parseInt(fields[2]);
            if (from < 0 || to < 0 || day < 0 || day > 6) {
                throw new IllegalArgumentException("Invalid query: " + line);
            }
            queries.add(new Stage1Search.Query(queries.size() + 1, fields[0], fields[1], day, from, to));
        }
        return queries;
    }
}
