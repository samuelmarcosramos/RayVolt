package com.rayvolt.backend.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "hubs")
@Schema(description = "A hub where scooters are parked, with its position", example = """
        {"id": 1, "name": "North Gate", "department": "Security", "capacity": 20, "lat": 40.6331, "lon": -8.6594}""")
public class Hub {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String name;
    private String department;
    private int capacity;
    private Double lat;
    private Double lon;

    protected Hub() {
    }

    public Hub(Long id, String name, int capacity, Double lat, Double lon) {
        this.id = id;
        this.name = name;
        this.capacity = capacity;
        this.lat = lat;
        this.lon = lon;
    }

    public Hub(HubDetails details) { edit(details); }

    public void edit(HubDetails details) {
        name = details.name();
        department = details.department();
        capacity = details.capacity();
        lat = details.lat();
        lon = details.lon();
    }

    public String getDepartment() { return department; }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }

    public Double getLat() {
        return lat;
    }

    public Double getLon() {
        return lon;
    }
}
