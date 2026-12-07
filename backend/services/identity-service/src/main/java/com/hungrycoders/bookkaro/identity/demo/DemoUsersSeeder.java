package com.hungrycoders.bookkaro.identity.demo;

import com.hungrycoders.bookkaro.common.cluster.ClusterLock;
import com.hungrycoders.bookkaro.common.security.Role;
import com.hungrycoders.bookkaro.identity.service.AuthService;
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

    DemoUsersSeeder(AuthService auth, ClusterLock clusterLock) {
        this.auth = auth;
        this.clusterLock = clusterLock;
    }

    @Override
    public void run(ApplicationArguments args) {
        clusterLock.runExclusively("demo-users-seeder", () -> {
            auth.createIfMissing("BookKaro Admin", "admin@bookkaro.dev", "+91 90000 00001", "Admin@1234", Role.ADMIN);
            auth.createIfMissing("Demo User", "demo@bookkaro.dev", "+91 90000 00002", "Demo@1234", Role.CUSTOMER);
            auth.createIfMissing("Priya Sharma", "priya@bookkaro.dev", "+91 90000 00003", "Priya@1234", Role.CUSTOMER);
        });
    }
}
