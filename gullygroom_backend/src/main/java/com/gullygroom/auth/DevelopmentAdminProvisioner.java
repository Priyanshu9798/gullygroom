package com.gullygroom.auth;

import com.gullygroom.user.IdentifierNormalizer;
import javax.sql.DataSource;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Local, explicit, one-shot Development administrator provisioning. */
@Component
@Profile("provisioning & !prod & !production")
@ConditionalOnProperty(name = "app.admin-provision.enabled", havingValue = "true")
public class DevelopmentAdminProvisioner implements ApplicationRunner {
    private final DevelopmentAdminProvisioningService provisioning;
    private final DataSource dataSource;
    private final Environment environment;
    private final ConfigurableApplicationContext context;
    private final ProvisioningPasswordReader passwordReader;

    public DevelopmentAdminProvisioner(DevelopmentAdminProvisioningService provisioning,
            DataSource dataSource, Environment environment, ConfigurableApplicationContext context,
            ProvisioningPasswordReader passwordReader) {
        this.provisioning = provisioning; this.dataSource = dataSource; this.environment = environment; this.context = context; this.passwordReader = passwordReader;
    }

    @Override public void run(ApplicationArguments args) throws Exception {
        String operation = value(args, "app.admin-provision.operation", "");
        String email = normalize(value(args, "app.admin-provision.email", ""));
        String expectedHost = value(args, "app.admin-provision.expected-db-host", "");
        if (!StringUtils.hasText(expectedHost) || !StringUtils.hasText(email)
                || !(operation.equals("create") || operation.equals("repair-profile") || operation.equals("disable"))) {
            throw new IllegalArgumentException("Provisioner requires --operation=create|disable --email and --expected-db-host.");
        }
        verifyDevelopmentDatabase(expectedHost);
        if (operation.equals("create")) {
            char[] password = passwordReader.readPassword();
            try { provisioning.create(email, new String(password)); } finally { java.util.Arrays.fill(password, '\0'); }
        } else if (operation.equals("repair-profile")) { provisioning.repairProfile(email);
        } else { provisioning.disable(email); }
        if (!environment.getProperty("app.admin-provision.keep-context", Boolean.class, false)) context.close();
    }

    private void verifyDevelopmentDatabase(String expectedHost) throws Exception {
        if (environment.matchesProfiles("prod", "production") || "production".equalsIgnoreCase(environment.getProperty("APP_ENV")))
            throw new IllegalStateException("Provisioner refuses production execution.");
        try (var connection = dataSource.getConnection()) {
            String url = connection.getMetaData().getURL();
            if (!url.contains(expectedHost)) throw new IllegalStateException("Database host identity mismatch; no mutation performed.");
        }
    }

    private static String value(ApplicationArguments args, String name, String fallback) {
        return args.getOptionValues(name) == null ? fallback : args.getOptionValues(name).get(0);
    }
    private static String normalize(String email) { return IdentifierNormalizer.normalizeEmail(email); }
}
