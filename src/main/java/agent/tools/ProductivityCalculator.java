package agent.tools;

/**
 * Implements the core COP1800C software-requirements assignment logic:
 * computing the actual hours required to complete a task based on a person's
 * productivity percentage.
 *
 * <p>Core Formula:
 * <pre>
 *   productivityRatio   = productivityPercentage / 100.0
 *   actualHoursRequired = taskHours / productivityRatio
 * </pre>
 */
public final class ProductivityCalculator {

    private ProductivityCalculator() {
        // Utility class; prevent instantiation.
    }

    /**
     * Immutable result object containing both the inputs and the computed actual hours,
     * useful for UI breakdowns and AI tool responses.
     */
    public record CalculationResult(
            double taskHours,
            double productivityPercentage,
            double productivityRatio,
            double actualHoursRequired
    ) {
        /**
         * Formats a human-readable explanation of the calculation step by step.
         *
         * @return Formatted formula breakdown string.
         */
        public String formatBreakdown() {
            return String.format(
                    "%.2f task-hours / (%.2f%% -> %.4f) = %.2f actual hours required",
                    taskHours,
                    productivityPercentage,
                    productivityRatio,
                    actualHoursRequired
            );
        }
    }

    /**
     * Computes the actual hours required using a productivity value expressed as a
     * percentage (for example, 80.0 for 80%, 100.0 for 100%, or 125.0 for 125%).
     *
     * @param taskHours              Estimated task hours at standard 100% pace (must be >= 0).
     * @param productivityPercentage Person's productivity percentage on a 0-100+ scale (must be > 0).
     * @return Detailed {@link CalculationResult} containing the actual hours required.
     * @throws IllegalArgumentException if inputs are NaN, infinite, negative, or if productivity is <= 0.
     */
    public static CalculationResult calculateFromPercent(double taskHours, double productivityPercentage) {
        validateTaskHours(taskHours);
        if (Double.isNaN(productivityPercentage)
                || Double.isInfinite(productivityPercentage)
                || productivityPercentage <= 0) {
            throw new IllegalArgumentException(
                    "Productivity percentage must be a finite number greater than 0 (e.g., 80 for 80%)."
            );
        }

        // Convert percentage (e.g., 80%) to decimal ratio (0.80) before dividing.
        double productivityRatio = productivityPercentage / 100.0;
        double actualHours = taskHours / productivityRatio;

        return new CalculationResult(taskHours, productivityPercentage, productivityRatio, actualHours);
    }

    /**
     * Computes the actual hours required using a productivity value already expressed
     * as a decimal ratio (for example, 0.80 for 80%).
     *
     * @param taskHours         Estimated task hours at standard 100% pace (must be >= 0).
     * @param productivityRatio Productivity expressed as a decimal ratio (must be > 0).
     * @return Detailed {@link CalculationResult} containing the actual hours required.
     */
    public static CalculationResult calculateFromRatio(double taskHours, double productivityRatio) {
        validateTaskHours(taskHours);
        if (Double.isNaN(productivityRatio)
                || Double.isInfinite(productivityRatio)
                || productivityRatio <= 0) {
            throw new IllegalArgumentException(
                    "Productivity ratio must be a finite number greater than 0 (e.g., 0.80 for 80%)."
            );
        }

        double actualHours = taskHours / productivityRatio;
        return new CalculationResult(taskHours, productivityRatio * 100.0, productivityRatio, actualHours);
    }

    /**
     * Rounds a double value to two decimal places for clean display in UI and reports.
     *
     * @param value Raw floating-point value.
     * @return Value rounded to 2 decimal places.
     */
    public static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static void validateTaskHours(double taskHours) {
        if (Double.isNaN(taskHours) || Double.isInfinite(taskHours) || taskHours < 0) {
            throw new IllegalArgumentException("Task hours must be a finite number greater than or equal to 0.");
        }
    }
}
