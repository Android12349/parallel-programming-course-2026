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
        if (args.length != 2) {
            System.err.println("Usage: java -cp out lab3.Stage1Main <schedule.bin> <queries.txt>");
            System.exit(2);
        }

        Schedule schedule = Schedule.open(Path.of(args[0]));
        List<Stage1Search.Query> queries = readQueries(Path.of(args[1]), schedule);
        Stage1Search search = new Stage1Search(new FlightIndex(schedule));
        for (Stage1Search.Query query : queries) {
            long start = System.nanoTime();
            Stage1Search.FirstFlights first = search.firstFlights(query);
            Stage1Search.Result result = search.searchRange(query, first, first.start(), first.end());
            List<Stage1Search.Route> top = result.sortedTop();
            double elapsed = (System.nanoTime() - start) / 1e6;
            System.out.printf(Locale.ROOT, "Q%d %s %s %d count=%d ms=%.3f%n",
                    query.number(), query.fromCode(), query.toCode(), query.day(), result.count(), elapsed);
            for (Stage1Search.Route route : top) {
                System.out.printf("  %d %d %s%n", route.price(), route.duration(), route.flightIds());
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
