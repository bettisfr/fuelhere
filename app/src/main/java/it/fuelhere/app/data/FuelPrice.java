package it.fuelhere.app.data;

/**
 * One price at a station: the product as the station names it, its category, self-service or attended,
 * the price per litre or kilogram in euros, and when the operator last reported it, in epoch seconds.
 */
public record FuelPrice(long stationId, String label, FuelType type, boolean self, double price, long reportedAt) {}
