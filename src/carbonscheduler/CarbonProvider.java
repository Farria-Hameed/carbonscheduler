package carbonscheduler;

public interface CarbonProvider {
    String name();
    /** Hourly intensity (gCO2/kWh) for the next `hours` hours; index 0 = current hour. */
    double[] hourlyForecast(String zone, int hours) throws Exception;
}