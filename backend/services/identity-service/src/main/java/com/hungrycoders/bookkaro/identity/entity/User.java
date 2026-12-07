package com.hungrycoders.bookkaro.identity.entity;

import com.hungrycoders.bookkaro.common.domain.BaseEntity;
import com.hungrycoders.bookkaro.common.security.AuthenticatedUser;
import com.hungrycoders.bookkaro.common.security.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A BookKaro account. Table is "app_user" because "user" is a reserved word in Postgres. */
@Entity
@Table(name = "app_user", schema = "identity")
public class User extends BaseEntity {

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false, unique = true, length = 160)
    private String email;

    @Column(length = 20)
    private String phone;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(name = "preferred_city", length = 60)
    private String preferredCity;

    protected User() {
        // for JPA
    }

    public User(String name, String email, String phone, String passwordHash, Role role) {
        this.name = name;
        this.email = normalise(email);
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    public static String normalise(String email) {
        return email == null ? null : email.trim().toLowerCase();
    }

    public void changePreferredCity(String city) {
        this.preferredCity = city;
    }

    public AuthenticatedUser toPrincipal() {
        return new AuthenticatedUser(getId(), email, name, role);
    }

    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public String getPreferredCity() { return preferredCity; }
}
