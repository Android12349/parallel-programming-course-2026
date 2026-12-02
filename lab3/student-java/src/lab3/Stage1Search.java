package lab3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

final class Stage1Search {
    private static final int DAY_MINUTES = 1_440;
    private static final int MIN_WAIT = 60;
    private static final int MAX_WAIT = 360;
    private static final int MISSING = -1;
    private static final int TOP_SIZE = 10;

    private final FlightIndex index;

    Stage1Search(FlightIndex index) {
        this.index = index;
    }

    record Query(int number, String fromCode, String toCode, int day, int from, int to) {}

    record FirstFlights(int[] ids, int start, int end) {
        int size() {
            return end - start;
        }
    }

    record Route(int price, int duration, int first, int second, int third) {
        String flightIds() {
            if (second == MISSING) return Integer.toString(first);
            if (third == MISSING) return first + "-" + second;
            return first + "-" + second + "-" + third;
        }
    }

    private static final Comparator<Route> BEST_FIRST = (a, b) ->
            compare(a.price(), a.duration(), a.first(), a.second(), a.third(), b);

    private static int compare(int price, int duration, int first, int second, int third, Route other) {
        int order = Integer.compare(price, other.price());
        if (order != 0) return order;
        order = Integer.compare(duration, other.duration());
        if (order != 0) return order;
        order = Integer.compare(first, other.first());
        if (order != 0) return order;
        order = Integer.compare(second, other.second());
        if (order != 0) return order;
        return Integer.compare(third, other.third());
    }

    static final class Result {
        private final PriorityQueue<Route> best = new PriorityQueue<>(TOP_SIZE, BEST_FIRST.reversed());
        private long count;

        long count() {
            return count;
        }

        boolean canEnterTop(int minimumPrice) {
            return best.size() < TOP_SIZE || minimumPrice <= best.element().price();
        }

        void consider(int price, int duration, int first, int second, int third) {
            if (best.size() == TOP_SIZE) {
                if (compare(price, duration, first, second, third, best.element()) >= 0) return;
                best.remove();
            }
            best.add(new Route(price, duration, first, second, third));
        }

        void merge(Result other) {
            count += other.count;
            for (Route route : other.best) {
                consider(route.price(), route.duration(), route.first(), route.second(), route.third());
            }
        }

        List<Route> sortedTop() {
            List<Route> routes = new ArrayList<>(best);
            routes.sort(BEST_FIRST);
            return routes;
        }
    }

    FirstFlights firstFlights(Query query) {
        int[] ids = index.from(query.from());
        int dayStart = query.day() * DAY_MINUTES;
        return new FirstFlights(ids, index.lowerBound(ids, dayStart), index.lowerBound(ids, dayStart + DAY_MINUTES));
    }

    Result searchRange(Query query, FirstFlights firstFlights, int start, int end) {
        Result result = new Result();
        if (query.from() == query.to()) return result;

        for (int i = start; i < end; i++) {
            int first = firstFlights.ids()[i];
            int firstStop = index.destination[first];
            if (firstStop == query.from()) continue;

            int departure = index.departure[first];
            int firstArrival = index.arrival[first];
            int firstPrice = index.price[first];
            if (firstStop == query.to()) {
                result.count++;
                result.consider(firstPrice, firstArrival - departure, first, MISSING, MISSING);
                continue;
            }

            int[] seconds = index.from(firstStop);
            int secondStart = index.lowerBound(seconds, firstArrival + MIN_WAIT);
            int secondEnd = index.lowerBound(seconds, firstArrival + MAX_WAIT + 1);
            for (int j = secondStart; j < secondEnd; j++) {
                int second = seconds[j];
                int secondStop = index.destination[second];
                if (secondStop == query.from() || secondStop == firstStop) continue;

                int secondArrival = index.arrival[second];
                int price = firstPrice + index.price[second];
                if (secondStop == query.to()) {
                    result.count++;
                    result.consider(price, secondArrival - departure, first, second, MISSING);
                    continue;
                }

                int[] thirds = index.fromTo(secondStop, query.to());
                if (thirds.length == 0) continue;
                int thirdStart = index.lowerBound(thirds, secondArrival + MIN_WAIT);
                int thirdEnd = index.lowerBound(thirds, secondArrival + MAX_WAIT + 1);
                result.count += thirdEnd - thirdStart;
                if (!result.canEnterTop(price + index.minPrice(secondStop, query.to()))) continue;
                for (int k = thirdStart; k < thirdEnd; k++) {
                    int third = thirds[k];
                    result.consider(price + index.price[third], index.arrival[third] - departure, first, second, third);
                }
            }
        }
        return result;
    }
}
