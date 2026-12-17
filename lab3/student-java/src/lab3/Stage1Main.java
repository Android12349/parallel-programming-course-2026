package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Stage1Main {
    private static final int MINUTES_PER_DAY = 1440;
    private static final int MIN_CONNECTION = 60;
    private static final int MAX_CONNECTION = 360;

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
        long oneStopCount = 0;
        long twoStopCount = 0;
        for (int i = start; i < end; i++) {
            int firstFlight = departures[i];
            int firstStop = schedule.to(firstFlight);
            if (firstStop == origin) {
                continue;
            }
            if (firstStop == destination) {
                System.out.println(schedule.flight(firstFlight));
                directCount++;
                continue;
            }

            int firstArrival = schedule.arr(firstFlight);
            int[] secondFlights = index.departingFrom(firstStop);
            int secondStart = index.lowerBound(secondFlights, firstArrival + MIN_CONNECTION);
            int secondEnd = index.lowerBound(secondFlights, firstArrival + MAX_CONNECTION + 1);
            for (int j = secondStart; j < secondEnd; j++) {
                int secondFlight = secondFlights[j];
                int secondStop = schedule.to(secondFlight);
                if (secondStop == origin || secondStop == firstStop) {
                    continue;
                }
                if (secondStop == destination) {
                    oneStopCount++;
                    continue;
                }

                int secondArrival = schedule.arr(secondFlight);
                int[] thirdFlights = index.departingFromTo(secondStop, destination);
                int thirdStart = index.lowerBound(thirdFlights, secondArrival + MIN_CONNECTION);
                int thirdEnd = index.lowerBound(thirdFlights, secondArrival + MAX_CONNECTION + 1);
                twoStopCount += thirdEnd - thirdStart;
            }
        }
        System.out.println("Direct flights: " + directCount);
        System.out.println("Routes with one stop: " + oneStopCount);
        System.out.println("Routes with two stops: " + twoStopCount);
        System.out.println("Total routes: " + (directCount + oneStopCount + twoStopCount));
    }
}
