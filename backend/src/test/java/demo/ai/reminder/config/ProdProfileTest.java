package demo.ai.reminder.config;

import com.zaxxer.hikari.HikariDataSource;
import demo.ai.reminder.ReminderApplication;
import demo.ai.reminder.security.JwtProperties;
import demo.ai.reminder.security.LoginAttemptProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProdProfileTest {

    private static final String TEST_DB_URL = "jdbc:tc:mysql:8.4:///reminder?TC_DAEMON=true";
    private static final String TEST_JWT_SECRET = "prod-profile-test-jwt-secret-0123456789abcdef";

    @Nested
    @SpringBootTest(properties = {
            "DB_URL=" + TEST_DB_URL,
            "DB_USERNAME=test",
            "DB_PASSWORD=test",
            "JWT_SECRET=" + TEST_JWT_SECRET,
            "LOGIN_ATTEMPT_STORE=redis",
            "JWT_COOKIE_SECURE=false"
    })
    @ActiveProfiles("prod")
    class WithRequiredVariables {

        @Autowired
        private Environment environment;

        @Autowired
        private JwtProperties jwtProperties;

        @Autowired
        private LoginAttemptProperties loginAttemptProperties;

        @Autowired
        private ApplicationContext applicationContext;

        @Autowired
        private HikariDataSource dataSource;

        @Test
        @DisplayName("prod 프로파일은 환경변수와 관계없이 Secure 쿠키와 memory 로그인 시도 기록을 쓴다")
        void prodProfile_fixesSecureCookieAndMemoryStore() {
            assertThat(jwtProperties.cookieSecure()).isTrue();
            assertThat(loginAttemptProperties.store()).isEqualTo(LoginAttemptProperties.Store.MEMORY);
        }

        @Test
        @DisplayName("prod 프로파일은 앱 포트 8080을 쓰고 SQL 디버그 로그를 끈다")
        void prodProfile_usesAppPortAndDisablesSqlDebugLog() {
            assertThat(environment.getProperty("server.port")).isEqualTo("8080");
            assertThat(environment.getProperty("logging.level.org.hibernate.SQL")).isEqualTo("info");
        }

        @Test
        @DisplayName("prod 프로파일은 256MB 메모리에 맞춰 Redis 연결을 만들지 않고 Tomcat 스레드와 DB 연결 수를 줄인다")
        void prodProfile_reducesMemoryFootprint() {
            assertThat(applicationContext.getBeanNamesForType(RedisConnectionFactory.class)).isEmpty();
            assertThat(environment.getProperty("server.tomcat.threads.max")).isEqualTo("20");
            assertThat(dataSource.getMaximumPoolSize()).isEqualTo(5);
        }

        @Test
        @DisplayName("prod 프로파일은 로컬 기본값 대신 환경변수의 DB 접속 정보와 JWT 비밀 값을 쓴다")
        void prodProfile_usesEnvironmentVariablesInsteadOfLocalDefaults() {
            assertThat(environment.getProperty("spring.datasource.url")).isEqualTo(TEST_DB_URL);
            assertThat(environment.getProperty("spring.datasource.username")).isEqualTo("test");
            assertThat(environment.getProperty("app.jwt.secret")).isEqualTo(TEST_JWT_SECRET);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET"})
    @DisplayName("prod 프로파일에서 필수 환경변수가 하나라도 없으면 기동에 실패한다")
    void prodProfile_withoutRequiredVariable_failsToStart(String missingVariable) {
        Map<String, Object> properties = requiredVariables();
        properties.remove(missingVariable);

        assertThatThrownBy(() -> startProd(properties).close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Required properties are not set: " + missingVariable);
    }

    @Test
    @DisplayName("prod 프로파일에서 필수 환경변수가 빈 값이면 기동에 실패한다")
    void prodProfile_withBlankRequiredVariable_failsToStart() {
        Map<String, Object> properties = requiredVariables();
        properties.put("DB_PASSWORD", " ");

        assertThatThrownBy(() -> startProd(properties).close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Required properties are not set: DB_PASSWORD");
    }

    @Test
    @DisplayName("prod 프로파일에서 필수 환경변수가 모두 없으면 빠진 이름을 모두 알려준다")
    void prodProfile_withoutAnyRequiredVariable_listsAllMissingNames() {
        assertThatThrownBy(() -> startProd(new HashMap<>()).close())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Required properties are not set: DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET");
    }

    private static Map<String, Object> requiredVariables() {
        return new HashMap<>(Map.of(
                "DB_URL", TEST_DB_URL,
                "DB_USERNAME", "test",
                "DB_PASSWORD", "test",
                "JWT_SECRET", TEST_JWT_SECRET));
    }

    private static AutoCloseable startProd(Map<String, Object> properties) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new MapPropertySource("prodProfileTest", properties));

        SpringApplication application = new SpringApplication(ReminderApplication.class);
        application.setEnvironment(environment);
        application.setAdditionalProfiles("prod");
        return application.run();
    }
}
