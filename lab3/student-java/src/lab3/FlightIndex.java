package lab3;

import java.util.Arrays;

final class FlightIndex {
    private static final int[] EMPTY = new int[0];

    final int[] departure;
    final int[] arrival;
    final int[] destination;
    final int[] price;
    private final int airports;
    private final int[][] byOrigin;
    private final int[][] bySegment;
    private final int[] minSegmentPrice;

    FlightIndex(Schedule schedule) {
        int flights = schedule.nFlights;
        airports = schedule.nAirports;
        departure = new int[flights];
        arrival = new int[flights];
        destination = new int[flights];
        price = new int[flights];
        int[] origin = new int[flights];
        int[] originSizes = new int[airports];
        int[] segmentSizes = new int[airports * airports];
        minSegmentPrice = new int[segmentSizes.length];
        Arrays.fill(minSegmentPrice, Integer.MAX_VALUE);
        int lastDeparture = 0;

        for (int id = 0; id < flights; id++) {
            int from = schedule.from(id);
            int to = schedule.to(id);
            origin[id] = from;
            destination[id] = to;
            arrival[id] = schedule.arr(id);
            departure[id] = schedule.dep(id);
            price[id] = schedule.price(id);
            originSizes[from]++;
            int segment = segment(from, to);
            segmentSizes[segment]++;
            minSegmentPrice[segment] = Math.min(minSegmentPrice[segment], price[id]);
            lastDeparture = Math.max(lastDeparture, departure[id]);
        }

        int[] nextAtMinute = new int[lastDeparture + 1];
        for (int minute : departure) nextAtMinute[minute]++;
        int offset = 0;
        for (int minute = 0; minute < nextAtMinute.length; minute++) {
            int size = nextAtMinute[minute];
            nextAtMinute[minute] = offset;
            offset += size;
        }
        int[] chronological = new int[flights];
        for (int id = 0; id < flights; id++) chronological[nextAtMinute[departure[id]]++] = id;

        byOrigin = allocateLists(originSizes);
        bySegment = allocateLists(segmentSizes);
        int[] nextInOrigin = new int[originSizes.length];
        int[] nextInSegment = new int[segmentSizes.length];
        for (int id : chronological) {
            int from = origin[id];
            int segment = segment(from, destination[id]);
            byOrigin[from][nextInOrigin[from]++] = id;
            bySegment[segment][nextInSegment[segment]++] = id;
        }
    }

    private static int[][] allocateLists(int[] sizes) {
        int[][] lists = new int[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            lists[i] = sizes[i] == 0 ? EMPTY : new int[sizes[i]];
        }
        return lists;
    }

    private int segment(int from, int to) {
        return from * airports + to;
    }

    int[] from(int airport) {
        return byOrigin[airport];
    }

    int[] fromTo(int from, int to) {
        return bySegment[segment(from, to)];
    }

    int minPrice(int from, int to) {
        return minSegmentPrice[segment(from, to)];
    }

    int lowerBound(int[] ids, int minute) {
        int left = 0;
        int right = ids.length;
        while (left < right) {
            int middle = left + (right - left) / 2;
            if (departure[ids[middle]] < minute) left = middle + 1;
            else right = middle;
        }
        return left;
    }
}
