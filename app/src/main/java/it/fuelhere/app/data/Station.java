package it.fuelhere.app.data;

/** A fuel station as the registry lists it. {@code highway} marks highway service areas. */
public record Station(long id, String operator, String brand, String name, String address, String municipality,
                      String province, boolean highway, double latitude, double longitude) {}
