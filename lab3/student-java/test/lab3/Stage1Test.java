package lab3;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class Stage1Test {
    private static final int A = 0, B = 1, C = 2, D = 3;

    private record FlightRow(int from, int to, int dep, int arr, int price) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Stage1Test needs a temporary schedule path");
        List<FlightRow> flights = new ArrayList<>(List.of(
                new FlightRow(A, B, 1300, 1380, 100),
                new FlightRow(B, D, 1439, 1499, 10),
                new FlightRow(B, D, 1440, 1500, 30),
                new FlightRow(B, D, 1740, 1800, 15),
                new FlightRow(B, D, 1741, 1801, 1),
                new FlightRow(A, D, 1400, 1530, 130),
                new FlightRow(A, D, 1401, 1531, 130),
                new FlightRow(B, C, 1500, 1550, 10),
                new FlightRow(C, D, 1610, 1680, 5),
                new FlightRow(C, B, 1610, 1670, 1),
                new FlightRow(B, A, 1500, 1550, 1),
                new FlightRow(A, D, 1610, 1680, 1),
                new FlightRow(A, D, 1440, 1500, 1),
                new FlightRow(B, B, 1500, 1550, 1)
        ));
        for (int id = 14; id < 26; id++) flights.add(new FlightRow(A, D, 1400, 1530, 130));

        Path file = Path.of(args[0]);
        writeSchedule(file, flights);
        Stage1Search search = new Stage1Search(new FlightIndex(Schedule.open(file)));
        for (Stage1Runner.Mode mode : Stage1Runner.Mode.values()) {
            for (int threads : new int[]{1, 4}) {
                for (int threshold : new int[]{1, 64}) {
                    try (Stage1Runner runner = new Stage1Runner(search, mode, threads, threshold)) {
                        check(runner, new Stage1Search.Query(1, "AAA", "DDD", 0, A, D), 17,
                                List.of("115 380 0-7-8", "115 500 0-3",
                                        "130 130 5", "130 130 6", "130 130 14", "130 130 15",
                                        "130 130 16", "130 130 17", "130 130 18", "130 130 19"));
                        check(runner, new Stage1Search.Query(2, "AAA", "DDD", 1, A, D), 2,
                                List.of("1 60 12", "1 70 11"));
                        check(runner, new Stage1Search.Query(3, "DDD", "AAA", 0, D, A), 0, List.of());
                        check(runner, new Stage1Search.Query(4, "AAA", "AAA", 0, A, A), 0, List.of());
                    }
                }
            }
        }
        System.out.println("Stage1Test: route rules, top-10, and per-worker counts passed in all modes");
    }

    private static void check(Stage1Runner runner, Stage1Search.Query query, long count, List<String> expected)
            throws Exception {
        Stage1Runner.Run run = runner.run(query, true);
        List<String> actual = run.top().stream()
                .map(route -> route.price() + " " + route.duration() + " " + route.flightIds())
                .toList();
        if (run.count() != count || Arrays.stream(run.work().routes()).sum() != count || !actual.equals(expected)) {
            throw new AssertionError(query + ": expected " + count + " and " + expected
                    + ", got " + run.count() + " and " + actual);
        }
    }

    private static void writeSchedule(Path path, List<FlightRow> flights) throws Exception {
        byte[] codes = "AAABBBCCCDDDXX".getBytes(StandardCharsets.US_ASCII);
        ByteBuffer data = ByteBuffer.allocate(16 + codes.length + flights.size() * 20).order(ByteOrder.LITTLE_ENDIAN);
        data.put("FLT1".getBytes(StandardCharsets.US_ASCII)).putInt(4).putInt(1).putInt(flights.size()).put(codes);
        for (int id = 0; id < flights.size(); id++) {
            FlightRow row = flights.get(id);
            data.putInt(row.dep()).putInt(row.arr()).putShort((short) row.from()).putShort((short) row.to());
            data.putShort((short) 0).putShort((short) id).putInt(row.price());
        }
        Files.write(path, data.array());
    }
}
