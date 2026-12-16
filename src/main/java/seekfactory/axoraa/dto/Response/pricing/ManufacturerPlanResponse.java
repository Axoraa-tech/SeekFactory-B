package seekfactory.axoraa.dto.Response.pricing;

import java.math.BigDecimal;

/**
 * A factory membership plan as the seller hub and the admin show it: yearly price in USD and what
 * the plan allows. Limits of 1000 mean unlimited.
 *
 * @param freeSlots     Basic only: approved factories that get the Basic listing free (null otherwise)
 * @param freeSlotsUsed Basic only: approved factories so far (null otherwise)
 */
public record ManufacturerPlanResponse(String code, String name, BigDecimal priceUsd, int productLimit,
                                       int videoLimit, Integer freeSlots, Integer freeSlotsUsed) {}
