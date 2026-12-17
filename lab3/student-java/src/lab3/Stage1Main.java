package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public class Stage1Main {
    public static void main(String[] args) throws IOException {
        Path data = Path.of("data");
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));
        FlightIndex index = new FlightIndex(schedule);
        Stage1Search search = new Stage1Search(schedule, index);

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
            Stage1Search.Result result = search.search(origin, destination, day);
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
