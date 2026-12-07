package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.Arrays;
import java.util.List;

/** A cinema (multiplex) in a city, e.g. "Cineverse: Phoenix Mall, Mumbai". */
@Entity
@Table(name = "venue", schema = "catalog")
public class Venue extends BaseEntity {

    // LAZY: loading a venue should not automatically load its city row. Fetch it only when needed.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "city_id", foreignKey = @ForeignKey(name = "fk_venue_city"))
    private City city;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, length = 255)
    private String address;

    /** Comma separated, e.g. "Parking,Food Court,Wheelchair Access" (kept simple on purpose). */
    @Column(length = 255)
    private String amenities;

    protected Venue() {
    }

    public Venue(City city, String name, String address, List<String> amenities) {
        this.city = city;
        this.name = name;
        this.address = address;
        this.amenities = amenities == null ? null : String.join(",", amenities);
    }

    public List<String> amenityList() {
        return amenities == null || amenities.isBlank() ? List.of() : Arrays.stream(amenities.split(",")).toList();
    }

    public City getCity() { return city; }
    public String getName() { return name; }
    public String getAddress() { return address; }
}
