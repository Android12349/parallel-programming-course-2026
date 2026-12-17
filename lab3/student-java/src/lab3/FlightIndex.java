package lab3;

final class FlightIndex {
    private final Schedule schedule;
    private final int[][] byOrigin;

    FlightIndex(Schedule schedule) {
        this.schedule = schedule;
        int[] flightsPerAirport = new int[schedule.nAirports];
        int lastDeparture = 0;
        for (int id = 0; id < schedule.nFlights; id++) {
            flightsPerAirport[schedule.from(id)]++;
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

        int[] nextAtAirport = new int[schedule.nAirports];
        for (int id : chronological) {
            int airport = schedule.from(id);
            byOrigin[airport][nextAtAirport[airport]++] = id;
        }
    }

    int[] departingFrom(int airport) {
        return byOrigin[airport];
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
