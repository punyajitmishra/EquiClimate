package equiclimate;

public class Region {
    public final String name;
    public final int population;
    public final double riskIndex;
    public final double incomeProxy;
    public final String groupLabel;

    public Region(String name, int population, double riskIndex, double incomeProxy, String groupLabel) {
        this.name = name;
        this.population = population;
        this.riskIndex = riskIndex;
        this.incomeProxy = incomeProxy;
        this.groupLabel = groupLabel;
    }

    public boolean isVulnerable() {
        return "vulnerable".equals(groupLabel);
    }
}
