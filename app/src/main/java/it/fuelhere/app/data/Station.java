package it.fuelhere.app.data;

/** A fuel station as the registry lists it. {@code motorway} marks service areas on motorways. */
public record Station(long id, String operator, String brand, String name, String address, String municipality,
                      String province, boolean motorway, double latitude, double longitude) {}
