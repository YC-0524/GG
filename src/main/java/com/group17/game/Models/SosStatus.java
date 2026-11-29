package com.group17.game.Models;

// New SOS posts start as OPEN and become SOLVED once owner finds a reply helpful
public enum SosStatus {
    OPEN("Open"),
    SOLVED("Solved");

    private final String label;

    SosStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}