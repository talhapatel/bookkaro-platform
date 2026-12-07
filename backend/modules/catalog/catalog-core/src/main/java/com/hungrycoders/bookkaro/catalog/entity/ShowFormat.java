package com.hungrycoders.bookkaro.catalog.entity;

public enum ShowFormat {
    TWO_D("2D"),
    THREE_D("3D"),
    IMAX_2D("IMAX 2D"),
    IMAX_3D("IMAX 3D"),
    FOUR_DX("4DX");

    private final String label;

    ShowFormat(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
