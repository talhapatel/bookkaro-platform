package com.hungrycoders.bookkaro.identity.demo;

import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.common.security.Role;
import com.hungrycoders.bookkaro.identity.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Demo accounts, created on start if missing. Each service seeds only ITS OWN demo data
 * (identity: users, catalog: movies and shows, booking: coupons). The cluster lock makes sure only one replica does it.
 */
@Component
@ConditionalOnProperty(name = "bookkaro.demo.enabled", havingValue = "true")
class DemoUsersSeeder implements ApplicationRunner {

    private final AuthService auth;
    private final ClusterLock clusterLock;
    private final String adminPassword;

    /** On a PUBLIC demo server set DEMO_ADMIN_PASSWORD, so visitors cannot log in as admin with the documented one. */
    DemoUsersSeeder(AuthService auth, ClusterLock clusterLock,
                    @Value("${bookkaro.demo.admin-password:Admin@1234}") String adminPassword) {
        this.auth = auth;
        this.clusterLock = clusterLock;
        this.adminPassword = adminPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        clusterLock.runExclusively("demo-users-seeder", () -> {
            auth.createIfMissing("BookKaro Admin", "admin@bookkaro.dev", "+91 90000 00001", adminPassword, Role.ADMIN);
            auth.createIfMissing("Admin Demo", "admin-demo@bookkaro.dev", "+91 90000 00004",
                    "BookKaroView@1234", Role.DEMO_ADMIN);
            auth.createIfMissing("Demo User", "demo@bookkaro.dev", "+91 90000 00002", "Demo@1234", Role.CUSTOMER);
            auth.createIfMissing("Priya Sharma", "priya@bookkaro.dev", "+91 90000 00003", "Priya@1234", Role.CUSTOMER);
        });
    }
}
