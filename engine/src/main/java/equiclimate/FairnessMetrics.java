package equiclimate;

import java.util.List;
import java.util.Map;

public class FairnessMetrics {
    public static double computeAllocationGap(
        List<Region> regions,
        Map<String, Double> allocations,
        double totalBudget
    ) {
        double totalNeed = 0.0;
        double vulnerableNeed = 0.0;
        double vulnerableAllocation = 0.0;

        for (Region region : regions) {
            double need = region.riskIndex * region.population;
            totalNeed += need;
            if (region.isVulnerable()) {
                vulnerableNeed += need;
                vulnerableAllocation += allocations.get(region.name);
            }
        }

        return (vulnerableAllocation / totalBudget) - (vulnerableNeed / totalNeed);
    }
}
