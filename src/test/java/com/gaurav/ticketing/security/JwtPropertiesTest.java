package com.gaurav.ticketing.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;

class JwtPropertiesTest {

    private static final String VALID_BASE64_SECRET =
            "dGVzdC1qd3Qtc2VjcmV0LWtleS1mb3ItYXV0b21hdGVkLXRlc3RzLW9ubHktMjU2Yml0";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(TestConfig.class);

    @Test
    void binding_whenValidProperties_shouldBindAndRedactSecretInToString() {
        contextRunner
                .withPropertyValues(
                        "app.jwt.secret=" + VALID_BASE64_SECRET,
                        "app.jwt.expiration-ms=1800000"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    JwtProperties props = context.getBean(JwtProperties.class);
                    assertThat(props.expirationMs()).isEqualTo(1_800_000L);
                    assertThat(props.toString())
                            .contains("***REDACTED***")
                            .doesNotContain(VALID_BASE64_SECRET);
                });
    }

    @Test
    void binding_whenSecretMissing_shouldFailStartup() {
        contextRunner
                .withPropertyValues("app.jwt.expiration-ms=1800000")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void binding_whenSecretTooShort_shouldFailStartup() {
        contextRunner
                .withPropertyValues(
                        "app.jwt.secret=dG9vLXNob3J0",
                        "app.jwt.expiration-ms=1800000"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void binding_whenExpirationNonPositive_shouldFailStartup() {
        contextRunner
                .withPropertyValues(
                        "app.jwt.secret=" + VALID_BASE64_SECRET,
                        "app.jwt.expiration-ms=0"
                )
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(JwtProperties.class)
    static class TestConfig {
    }
}
