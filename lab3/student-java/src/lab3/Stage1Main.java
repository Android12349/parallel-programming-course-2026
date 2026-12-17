package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class Stage1Main {
    public static void main(String[] args) throws IOException {
        Path data = Path.of("data");
        Schedule schedule = Schedule.open(data.resolve("schedule.bin"));

        Flight flight = schedule.flight(1406231);
        System.out.println(flight);
        System.out.println("Flight number: " + flight.airline() + schedule.flightNo(flight.id()));

        String firstQuery = Files.readAllLines(data.resolve("queries.txt")).getFirst();
        System.out.println("Q1: " + firstQuery);
    }
}
