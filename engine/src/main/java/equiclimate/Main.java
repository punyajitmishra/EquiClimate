package equiclimate;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main {
    private static final double DEFAULT_BUDGET = 10000000.0;

    public static void main(String[] args) throws Exception {
        String input = readStdin();
        Map<String, String> params = parseFlatJson(input);
        String mode = text(params, "mode", "single");

        if ("sensitivity".equals(mode)) {
            System.out.println(sensitivity(params));
        } else {
            System.out.println(single(params));
        }
    }

    private static String single(Map<String, String> params) {
        double a = number(params, "a", 1.0);
        double b = number(params, "b", 0.000001);
        double c = number(params, "c", 0.00005);
        double totalBudget = number(params, "totalBudget", DEFAULT_BUDGET);
        double missingPct = number(params, "missingPct", 0.0);
        double undercountFactor = number(params, "undercountFactor", 1.0);

        List<Region> regions = regions();
        AllocationEngine engine = new AllocationEngine(regions, totalBudget);
        Map<String, Double> baselineAllocations = engine.computeAllocations(a, b, c, 0.0, 1.0);
        Map<String, Double> biasedAllocations = engine.computeAllocations(a, b, c, missingPct, undercountFactor);
        List<AllocationEngine.Detail> baselineDetails = engine.computeDetails(a, b, c, 0.0, 1.0);
        List<AllocationEngine.Detail> biasedDetails = engine.computeDetails(a, b, c, missingPct, undercountFactor);

        StringBuilder json = new StringBuilder();
        json.append("{");
        json.append("\"baseline\":{");
        json.append("\"allocations\":").append(allocationJson(baselineAllocations)).append(",");
        json.append("\"allocationGap\":").append(FairnessMetrics.computeAllocationGap(regions, baselineAllocations, totalBudget));
        json.append("},");
        json.append("\"biased\":{");
        json.append("\"allocations\":").append(allocationJson(biasedAllocations)).append(",");
        json.append("\"allocationGap\":").append(FairnessMetrics.computeAllocationGap(regions, biasedAllocations, totalBudget));
        json.append("},");
        json.append("\"regions\":[");
        for (int i = 0; i < regions.size(); i++) {
            Region region = regions.get(i);
            AllocationEngine.Detail base = baselineDetails.get(i);
            AllocationEngine.Detail biased = biasedDetails.get(i);
            if (i > 0) {
                json.append(",");
            }
            json.append("{");
            json.append("\"name\":\"").append(escape(region.name)).append("\",");
            json.append("\"population\":").append(region.population).append(",");
            json.append("\"riskIndex\":").append(region.riskIndex).append(",");
            json.append("\"incomeProxy\":").append(region.incomeProxy).append(",");
            json.append("\"groupLabel\":\"").append(region.groupLabel).append("\",");
            json.append("\"effectiveRisk\":").append(biased.effectiveRisk).append(",");
            json.append("\"baselineScore\":").append(base.score).append(",");
            json.append("\"biasedScore\":").append(biased.score).append(",");
            json.append("\"baselineAllocation\":").append(base.allocation).append(",");
            json.append("\"biasedAllocation\":").append(biased.allocation);
            json.append("}");
        }
        json.append("]}");
        return json.toString();
    }

    private static String sensitivity(Map<String, String> params) {
        double a = number(params, "a", 1.0);
        double b = number(params, "b", 0.000001);
        double c = number(params, "c", 0.00005);
        double totalBudget = number(params, "totalBudget", DEFAULT_BUDGET);

        List<Region> regions = regions();
        AllocationEngine engine = new AllocationEngine(regions, totalBudget);
        StringBuilder json = new StringBuilder();
        json.append("{\"missingPctSweep\":[");
        for (int i = 0; i <= 10; i++) {
            double value = i * 0.05;
            Map<String, Double> allocations = engine.computeAllocations(a, b, c, value, 1.0);
            if (i > 0) {
                json.append(",");
            }
            json.append("{\"value\":").append(value)
                .append(",\"gap\":").append(FairnessMetrics.computeAllocationGap(regions, allocations, totalBudget))
                .append("}");
        }
        json.append("],\"undercountSweep\":[");
        for (int i = 0; i <= 10; i++) {
            double value = 1.0 - i * 0.03;
            Map<String, Double> allocations = engine.computeAllocations(a, b, c, 0.0, value);
            if (i > 0) {
                json.append(",");
            }
            json.append("{\"value\":").append(value)
                .append(",\"gap\":").append(FairnessMetrics.computeAllocationGap(regions, allocations, totalBudget))
                .append("}");
        }
        json.append("]}");
        return json.toString();
    }

    private static List<Region> regions() {
        List<Region> regions = new ArrayList<Region>();
        regions.add(new Region("Delta Commons", 420000, 0.86, 14200, "vulnerable"));
        regions.add(new Region("Marshview", 235000, 0.74, 18800, "vulnerable"));
        regions.add(new Region("Northbank", 590000, 0.51, 27600, "non_vulnerable"));
        regions.add(new Region("Pine Flats", 310000, 0.64, 22900, "vulnerable"));
        regions.add(new Region("Harbor East", 485000, 0.79, 41300, "non_vulnerable"));
        regions.add(new Region("Cedar Ridge", 176000, 0.33, 32100, "non_vulnerable"));
        regions.add(new Region("Lowland West", 365000, 0.91, 11900, "vulnerable"));
        regions.add(new Region("Summit Ward", 212000, 0.28, 46200, "non_vulnerable"));
        regions.add(new Region("Riverbend", 548000, 0.69, 24700, "vulnerable"));
        regions.add(new Region("Glassport", 295000, 0.58, 38900, "non_vulnerable"));
        regions.add(new Region("Mesa Verde", 156000, 0.42, 20500, "vulnerable"));
        regions.add(new Region("Old Quarry", 402000, 0.47, 35200, "non_vulnerable"));
        return regions;
    }

    private static String allocationJson(Map<String, Double> allocations) {
        StringBuilder json = new StringBuilder();
        json.append("{");
        int i = 0;
        for (Map.Entry<String, Double> entry : allocations.entrySet()) {
            if (i++ > 0) {
                json.append(",");
            }
            json.append("\"").append(escape(entry.getKey())).append("\":").append(entry.getValue());
        }
        json.append("}");
        return json.toString();
    }

    private static String readStdin() throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        StringBuilder input = new StringBuilder();
        String line;
        while ((line = reader.readLine()) != null) {
            input.append(line);
        }
        return input.toString();
    }

    private static Map<String, String> parseFlatJson(String input) {
        Map<String, String> params = new LinkedHashMap<String, String>();
        Pattern pattern = Pattern.compile("\"([^\"]+)\"\\s*:\\s*(\"([^\"]*)\"|-?\\d+(?:\\.\\d+)?(?:[eE][+-]?\\d+)?)");
        Matcher matcher = pattern.matcher(input);
        while (matcher.find()) {
            params.put(matcher.group(1), matcher.group(3) != null ? matcher.group(3) : matcher.group(2));
        }
        return params;
    }

    private static double number(Map<String, String> params, String key, double fallback) {
        try {
            return Double.parseDouble(params.containsKey(key) ? params.get(key) : String.valueOf(fallback));
        } catch (NumberFormatException exc) {
            return fallback;
        }
    }

    private static String text(Map<String, String> params, String key, String fallback) {
        return params.containsKey(key) ? params.get(key) : fallback;
    }

    private static String escape(String text) {
        return text.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
