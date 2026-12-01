package com.convitec.model;

/**
 * One of the ConviTEC stores. The location must match the name of
 * a vertex in the distribution graph.
 */
public final class Branch {

    private final String code;
    private final String name;
    private final String location;

    public Branch(String code, String name, String location) {
        this.code = requireText(code, "code");
        this.name = requireText(name, "name");
        this.location = requireText(location, "location");
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getLocation() {
        return location;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be empty");
        }
        return value.trim();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Branch)) {
            return false;
        }
        return code.equals(((Branch) other).code);
    }

    @Override
    public int hashCode() {
        return code.hashCode();
    }

    @Override
    public String toString() {
        return code + " - " + name + " (" + location + ")";
    }
}
