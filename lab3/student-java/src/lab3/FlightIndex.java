package lab3;

import java.util.Arrays;

final class FlightIndex {
    private final Schedule schedule;
    private final int[][] byOrigin;
    private final int[][] bySegment;
    private final int[] minPriceBySegment;

    FlightIndex(Schedule schedule) {
        this.schedule = schedule;
        int[] flightsPerAirport = new int[schedule.nAirports];
        int[] flightsPerSegment = new int[schedule.nAirports * schedule.nAirports];
        minPriceBySegment = new int[flightsPerSegment.length];
        Arrays.fill(minPriceBySegment, Integer.MAX_VALUE);
        int lastDeparture = 0;
        for (int id = 0; id < schedule.nFlights; id++) {
            int origin = schedule.from(id);
            int segment = segmentId(origin, schedule.to(id));
            flightsPerAirport[origin]++;
            flightsPerSegment[segment]++;
            minPriceBySegment[segment] = Math.min(minPriceBySegment[segment], schedule.price(id));
            lastDeparture = Math.max(lastDeparture, schedule.dep(id));
        }

        int[] nextAtMinute = new int[lastDeparture + 1];
        for (int id = 0; id < schedule.nFlights; id++) {
            nextAtMinute[schedule.dep(id)]++;
        }

        int position = 0;
        for (int minute = 0; minute < nextAtMinute.length; minute++) {
            int count = nextAtMinute[minute];
            nextAtMinute[minute] = position;
            position += count;
        }

        int[] chronological = new int[schedule.nFlights];
        for (int id = 0; id < schedule.nFlights; id++) {
            int minute = schedule.dep(id);
            chronological[nextAtMinute[minute]++] = id;
        }

        byOrigin = new int[schedule.nAirports][];
        for (int airport = 0; airport < byOrigin.length; airport++) {
            byOrigin[airport] = new int[flightsPerAirport[airport]];
        }

        bySegment = new int[flightsPerSegment.length][];
        for (int segment = 0; segment < bySegment.length; segment++) {
            bySegment[segment] = new int[flightsPerSegment[segment]];
        }

        int[] nextAtAirport = new int[schedule.nAirports];
        int[] nextAtSegment = new int[bySegment.length];
        for (int id : chronological) {
            int airport = schedule.from(id);
            int segment = segmentId(airport, schedule.to(id));
            byOrigin[airport][nextAtAirport[airport]++] = id;
            bySegment[segment][nextAtSegment[segment]++] = id;
        }
    }

    int[] departingFrom(int airport) {
        return byOrigin[airport];
    }

    int[] departingFromTo(int origin, int destination) {
        return bySegment[segmentId(origin, destination)];
    }

    int minPrice(int origin, int destination) {
        return minPriceBySegment[segmentId(origin, destination)];
    }

    private int segmentId(int origin, int destination) {
        return origin * schedule.nAirports + destination;
    }

    int lowerBound(int[] flightIds, int minute) {
        int left = 0;
        int right = flightIds.length;
        while (left < right) {
            int middle = left + (right - left) / 2;
            if (schedule.dep(flightIds[middle]) < minute) {
                left = middle + 1;
            } else {
                right = middle;
            }
        }
        return left;
    }
}
