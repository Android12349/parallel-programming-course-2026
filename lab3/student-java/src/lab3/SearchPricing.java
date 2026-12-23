package lab3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SearchPricing {
    private SearchPricing() {}

    static Set<PriceKey> uniqueKeys(Search search) {
        Set<PriceKey> keys = new LinkedHashSet<>();
        for (Search.Route route : search.routes()) {
            for (Flight flight : route.flights()) {
                keys.add(flight.priceKey());
            }
        }
        return keys;
    }

    static Answer buildAnswer(Search search, Map<PriceKey, PriceResult> responses) {
        List<Answer.RouteResult> results = new ArrayList<>(search.routes().size());
        for (Search.Route route : search.routes()) {
            results.add(priceRoute(route, responses));
        }
        return Answer.of(search, results);
    }

    private static Answer.RouteResult priceRoute(Search.Route route, Map<PriceKey, PriceResult> responses) {
        int total = 0;
        boolean allPriced = true;
        for (Flight flight : route.flights()) {
            PriceResult response = responses.get(flight.priceKey());
            if (response == null || !response.ok()) {
                allPriced = false;
                continue;
            }

            int price = response.priceOf(flight.id());
            if (price == -1) {
                return Answer.RouteResult.NO_SEATS;
            }
            total += price;
        }
        return allPriced ? Answer.RouteResult.priced(total) : Answer.RouteResult.UNPRICED;
    }
}
