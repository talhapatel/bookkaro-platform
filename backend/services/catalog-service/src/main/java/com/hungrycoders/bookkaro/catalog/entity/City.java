package com.hungrycoders.bookkaro.catalog.entity;

import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "city", schema = "catalog")
public class City extends BaseEntity {

    @Column(nullable = false, unique = true, length = 60)
    private String name;

    @Column(nullable = false, length = 60)
    private String state;

    protected City() {
    }

    public City(String name, String state) {
        this.name = name;
        this.state = state;
    }

    public String getName() { return name; }
    public String getState() { return state; }
}
