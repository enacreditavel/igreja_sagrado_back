package com.enalab.igreja.auth.domain;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record BrazilianAddress(String postalCode, String street, String number, String complement,
                               String neighborhood, String city, String state) {
    private static final Set<String> STATES = Set.of("AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO",
            "MA", "MT", "MS", "MG", "PA", "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP",
            "SE", "TO");

    public BrazilianAddress normalized() {
        return new BrazilianAddress(normalizePostalCode(postalCode), street.strip(), normalizeNumber(number),
                trim(complement), neighborhood.strip(), city.strip(), normalizeState(state));
    }

    public BrazilianAddress normalizedPartial() {
        String postal = trim(postalCode);
        String house = trim(number);
        String uf = trim(state);
        return new BrazilianAddress(postal == null ? null : normalizePostalCode(postal), trim(street),
                house == null ? null : normalizeNumber(house), trim(complement), trim(neighborhood), trim(city),
                uf == null ? null : normalizeState(uf));
    }

    public String partialDisplay() {
        String locality = city == null ? state : state == null ? city : city + "/" + state;
        return Stream.of(street, number, complement, neighborhood, locality,
                        postalCode == null ? null : "CEP " + postalCode)
                .filter(value -> value != null).collect(Collectors.joining(", "));
    }

    private static String normalizePostalCode(String value) {
        if (!value.matches("(?:[0-9]{5}-?[0-9]{3}|[0-9]{2}\\.[0-9]{3}-[0-9]{3})")) {
            throw new IllegalArgumentException();
        }
        return value.replace(".", "").replace("-", "");
    }

    private static String normalizeNumber(String value) {
        String houseNumber = value.strip().toUpperCase(Locale.ROOT);
        if (!houseNumber.matches("(?:S/N|[0-9][0-9A-Z /-]{0,14})")) {
            throw new IllegalArgumentException();
        }
        return houseNumber;
    }

    private static String normalizeState(String value) {
        String uf = value.strip().toUpperCase(Locale.ROOT);
        if (!STATES.contains(uf)) {
            throw new IllegalArgumentException();
        }
        return uf;
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public String display() {
        String location = street + ", " + number;
        if (complement != null) {
            location += ", " + complement;
        }
        return location + ", " + neighborhood + ", " + city + "/" + state + ", CEP " + postalCode;
    }
}
