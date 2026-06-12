package equiclimate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AllocationEngine {
    public static class Detail {
        public final Region region;
        public final double effectiveRisk;
        public final double score;
        public final double allocation;

        public Detail(Region region, double effectiveRisk, double score, double allocation) {
            this.region = region;
            this.effectiveRisk = effectiveRisk;
            this.score = score;
            this.allocation = allocation;
        }
    }

    private final List<Region> regions;
    private final double totalBudget;

    public AllocationEngine(List<Region> regions, double totalBudget) {
        this.regions = regions;
        this.totalBudget = totalBudget;
    }

    public Map<String, Double> computeAllocations(
        double a,
        double b,
        double c,
        double missingPct,
        double undercountFactor
    ) {
        List<Double> scores = new ArrayList<Double>();
        double totalScore = 0.0;

        for (Region region : regions) {
            double score = score(region, a, b, c, missingPct, undercountFactor);
            scores.add(score);
            totalScore += score;
        }

        Map<String, Double> allocations = new LinkedHashMap<String, Double>();
        for (int i = 0; i < regions.size(); i++) {
            Region region = regions.get(i);
            double allocation = totalScore <= 0
                ? totalBudget / regions.size()
                : totalBudget * scores.get(i) / totalScore;
            allocations.put(region.name, allocation);
        }
        return allocations;
    }

    public List<Detail> computeDetails(
        double a,
        double b,
        double c,
        double missingPct,
        double undercountFactor
    ) {
        Map<String, Double> allocations = computeAllocations(a, b, c, missingPct, undercountFactor);
        List<Detail> details = new ArrayList<Detail>();
        for (Region region : regions) {
            details.add(new Detail(
                region,
                effectiveRisk(region, missingPct, undercountFactor),
                score(region, a, b, c, missingPct, undercountFactor),
                allocations.get(region.name)
            ));
        }
        return details;
    }

    private double effectiveRisk(Region region, double missingPct, double undercountFactor) {
        if (!region.isVulnerable()) {
            return region.riskIndex;
        }
        return region.riskIndex * Math.max(0.0, 1.0 - missingPct) * undercountFactor;
    }

    private double score(Region region, double a, double b, double c, double missingPct, double undercountFactor) {
        double rawScore = a * effectiveRisk(region, missingPct, undercountFactor)
            + b * region.population
            - c * (region.incomeProxy / 1000.0);
        return Math.max(0.0, rawScore);
    }
}
