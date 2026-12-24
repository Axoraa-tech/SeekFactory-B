package seekfactory.axoraa.enums;

/**
 * How a buyer plan's price is described to buyers ("one-time", "/ month", "/ year").
 * Wording only: a plan stays active until an admin changes it, whichever is chosen.
 */
public enum BillingPeriod {
    ONE_TIME,
    MONTHLY,
    YEARLY
}
