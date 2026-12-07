package com.hungrycoders.bookkaro.catalog.config;

/** Cache names used by the catalog (keys appear in Redis as "bookkaro::&lt;name&gt;::&lt;key&gt;"). */
public final class CatalogCaches {

    public static final String CITIES = "catalog.cities";
    public static final String MOVIE = "catalog.movie";
    public static final String SHOWTIMES = "catalog.showtimes";

    private CatalogCaches() {
    }
}
