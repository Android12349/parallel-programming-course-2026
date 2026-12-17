package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Stage1Main {
    private static final int MINUTES_PER_DAY = 1440;

    public static void main(String[] args) throws IOException {
        Path data = Path.of("data");
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));

        Flight flight = schedule.flight(1406231);
        System.out.println(flight);
        System.out.println("Flight number: " + flight.airline() + schedule.flightNo(flight.id()));

        String firstQuery = Files.readAllLines(data.resolve("queries.txt")).getFirst();
        System.out.println("Q1: " + firstQuery);

        String[] query = firstQuery.strip().split("\\s+");
        int origin = schedule.airportId(query[0]);
        int destination = schedule.airportId(query[1]);
        int day = Integer.parseInt(query[2]);

        FlightIndex index = new FlightIndex(schedule);
        int[] departures = index.departingFrom(origin);
        int dayStart = day * MINUTES_PER_DAY;
        int start = index.lowerBound(departures, dayStart);
        int end = index.lowerBound(departures, dayStart + MINUTES_PER_DAY);
        System.out.println("Departures from " + query[0] + " on day " + day + ": " + (end - start));

        int directCount = 0;
        for (int i = start; i < end; i++) {
            int flightId = departures[i];
            if (schedule.to(flightId) == destination) {
                System.out.println(schedule.flight(flightId));
                directCount++;
            }
        }
        System.out.println("Direct flights: " + directCount);
    }
}
