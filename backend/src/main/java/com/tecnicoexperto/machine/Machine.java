package com.tecnicoexperto.machine;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "machines")
public class Machine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // el identificador del QR: no se puede cambiar
    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String uid;

    @Column(nullable = false, columnDefinition = "text")
    private String name;

    @Column(nullable = false, columnDefinition = "text")
    private String model;

    @Column(nullable = false, columnDefinition = "text")
    private String manufacturer;

    @Column(columnDefinition = "text")
    private String location;

    @Column(name = "install_date", columnDefinition = "date")
    private LocalDate installDate;

    @Column(name = "last_maintenance", columnDefinition = "date")
    private LocalDate lastMaintenance;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false, columnDefinition = "timestamptz")
    private Instant createdAt = Instant.now();

    protected Machine() {
        // para JPA
    }

    static Machine create(String uid, String name, String model, String manufacturer, String location,
                          LocalDate installDate, LocalDate lastMaintenance) {
        Machine machine = new Machine();
        machine.uid = uid;
        machine.update(name, model, manufacturer, location, installDate, lastMaintenance);
        return machine;
    }

    void update(String name, String model, String manufacturer, String location,
                LocalDate installDate, LocalDate lastMaintenance) {
        this.name = name;
        this.model = model;
        this.manufacturer = manufacturer;
        this.location = location;
        this.installDate = installDate;
        this.lastMaintenance = lastMaintenance;
    }

    void setActive(boolean active) {
        this.active = active;
    }

    public UUID getId() { return id; }

    public String getUid() {
        return uid;
    }

    public String getName() {
        return name;
    }

    public String getModel() {
        return model;
    }

    public String getManufacturer() {
        return manufacturer;
    }

    public String getLocation() {
        return location;
    }

    public LocalDate getInstallDate() {
        return installDate;
    }

    public LocalDate getLastMaintenance() {
        return lastMaintenance;
    }

    public boolean isActive() {
        return active;
    }
}
