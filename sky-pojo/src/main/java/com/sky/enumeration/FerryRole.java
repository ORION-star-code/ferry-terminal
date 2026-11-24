package com.sky.enumeration;

public enum FerryRole {
    ADMIN("/admin"),
    CLERK("/clerk"),
    PASSENGER("/");

    private final String landingPath;

    FerryRole(String landingPath) {
        this.landingPath = landingPath;
    }

    public String getLandingPath() {
        return landingPath;
    }
}
