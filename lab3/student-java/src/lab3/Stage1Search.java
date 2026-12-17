package lab3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

final class Stage1Search {
    private static final int MINUTES_PER_DAY = 1440;
    private static final int MIN_CONNECTION = 60;
    private static final int MAX_CONNECTION = 360;
    private static final int NO_FLIGHT = -1;
    private static final int TOP_SIZE = 10;

    private final Schedule schedule;
    private final FlightIndex index;

    Stage1Search(Schedule schedule, FlightIndex index) {
        this.schedule = schedule;
        this.index = index;
    }

    record Route(int price, int duration, int first, int second, int third) {
        String flightIds() {
            if (second == NO_FLIGHT) {
                return Integer.toString(first);
            }
            if (third == NO_FLIGHT) {
                return first + "-" + second;
            }
            return first + "-" + second + "-" + third;
        }
    }

    record Result(long count, List<Route> routes) {}

    record FirstFlights(int[] ids, int start, int end) {
        int size() {
            return end - start;
        }
    }

    private static final Comparator<Route> BEST_FIRST = Comparator.comparingInt(Route::price)
            .thenComparingInt(Route::duration)
            .thenComparingInt(Route::first)
            .thenComparingInt(Route::second)
            .thenComparingInt(Route::third);

    private static final class TopRoutes {
        private final PriorityQueue<Route> routes = new PriorityQueue<>(TOP_SIZE, BEST_FIRST.reversed());

        boolean canImprovePrice(int price) {
            return routes.size() < TOP_SIZE || price <= routes.element().price();
        }

        void offer(int price, int duration, int first, int second, int third) {
            if (!canImprovePrice(price)) {
                return;
            }
            offer(new Route(price, duration, first, second, third));
        }

        void offer(Route candidate) {
            if (routes.size() == TOP_SIZE) {
                if (BEST_FIRST.compare(candidate, routes.element()) >= 0) {
                    return;
                }
                routes.remove();
            }
            routes.add(candidate);
        }

        List<Route> sorted() {
            List<Route> result = new ArrayList<>(routes);
            result.sort(BEST_FIRST);
            return result;
        }
    }

    FirstFlights firstFlights(int origin, int day) {
        int[] departures = index.departingFrom(origin);
        int dayStart = day * MINUTES_PER_DAY;
        int start = index.lowerBound(departures, dayStart);
        int end = index.lowerBound(departures, dayStart + MINUTES_PER_DAY);
        return new FirstFlights(departures, start, end);
    }

    Result search(int origin, int destination, int day) {
        FirstFlights first = firstFlights(origin, day);
        return searchRange(origin, destination, first.ids(), first.start(), first.end());
    }

    Result searchRange(int origin, int destination, int[] departures, int start, int end) {
        if (origin == destination) {
            return new Result(0, List.of());
        }

        TopRoutes top = new TopRoutes();
        long count = 0;

        for (int i = start; i < end; i++) {
            int firstFlight = departures[i];
            int firstStop = schedule.to(firstFlight);
            if (firstStop == origin) {
                continue;
            }

            int departure = schedule.dep(firstFlight);
            int firstArrival = schedule.arr(firstFlight);
            int firstPrice = schedule.price(firstFlight);
            if (firstStop == destination) {
                count++;
                top.offer(firstPrice, firstArrival - departure, firstFlight, NO_FLIGHT, NO_FLIGHT);
                continue;
            }

            int[] secondFlights = index.departingFrom(firstStop);
            int secondStart = index.lowerBound(secondFlights, firstArrival + MIN_CONNECTION);
            int secondEnd = index.lowerBound(secondFlights, firstArrival + MAX_CONNECTION + 1);
            for (int j = secondStart; j < secondEnd; j++) {
                int secondFlight = secondFlights[j];
                int secondStop = schedule.to(secondFlight);
                if (secondStop == origin || secondStop == firstStop) {
                    continue;
                }

                int secondArrival = schedule.arr(secondFlight);
                int prefixPrice = firstPrice + schedule.price(secondFlight);
                if (secondStop == destination) {
                    count++;
                    top.offer(prefixPrice, secondArrival - departure, firstFlight, secondFlight, NO_FLIGHT);
                    continue;
                }

                int[] thirdFlights = index.departingFromTo(secondStop, destination);
                if (thirdFlights.length == 0) {
                    continue;
                }
                int thirdStart = index.lowerBound(thirdFlights, secondArrival + MIN_CONNECTION);
                int thirdEnd = index.lowerBound(thirdFlights, secondArrival + MAX_CONNECTION + 1);
                count += thirdEnd - thirdStart;
                if (!top.canImprovePrice(prefixPrice + index.minPrice(secondStop, destination))) {
                    continue;
                }

                for (int k = thirdStart; k < thirdEnd; k++) {
                    int thirdFlight = thirdFlights[k];
                    int price = prefixPrice + schedule.price(thirdFlight);
                    int duration = schedule.arr(thirdFlight) - departure;
                    top.offer(price, duration, firstFlight, secondFlight, thirdFlight);
                }
            }
        }
        return new Result(count, top.sorted());
    }

    static Result mergeResults(List<Result> parts) {
        TopRoutes top = new TopRoutes();
        long count = 0;
        for (Result part : parts) {
            count += part.count();
            for (Route route : part.routes()) {
                top.offer(route);
            }
        }
        return new Result(count, top.sorted());
    }
}
