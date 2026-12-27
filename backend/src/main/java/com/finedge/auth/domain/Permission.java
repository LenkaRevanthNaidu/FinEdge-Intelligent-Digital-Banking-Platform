package com.finedge.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Reference data, seeded by Flyway. */
@Entity
@Table(name = "permissions")
public class Permission {

    @Id
    private Short id;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String description;

    protected Permission() {
    }

    public String getCode() {
        return code;
    }
}
