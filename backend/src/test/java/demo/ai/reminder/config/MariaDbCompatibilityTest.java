package demo.ai.reminder.config;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.dialect.MariaDBDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mariadb.MariaDBContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@ExtendWith(OutputCaptureExtension.class)
class MariaDbCompatibilityTest {

    private static final String CLOUDTYPE_MARIADB_IMAGE = "mariadb:10.11.20";
    private static final String DB_PASSWORD = "mariadb-test-pw-7c1e";

    @Container
    private static final MariaDBContainer MARIADB = new MariaDBContainer(CLOUDTYPE_MARIADB_IMAGE)
            .withDatabaseName("reminder")
            .withPassword(DB_PASSWORD)
            .withCommand(
                    "--character-set-server=utf8mb4",
                    "--collation-server=utf8mb4_uca1400_ai_ci",
                    "--default-time-zone=+00:00");

    @DynamicPropertySource
    static void mariaDbDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MARIADB::getJdbcUrl);
        registry.add("spring.datasource.username", MARIADB::getUsername);
        registry.add("spring.datasource.password", MARIADB::getPassword);
    }

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("jdbc:mariadb:// URL로 접속하면 MariaDB 드라이버와 Hibernate MariaDB 방언을 쓴다")
    void mariaDbUrl_selectsMariaDbDriverAndDialect() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();

            assertThat(metaData.getURL()).startsWith("jdbc:mariadb://");
            assertThat(metaData.getDriverName()).containsIgnoringCase("MariaDB");
            assertThat(metaData.getDatabaseProductVersion()).startsWith("10.11.");
        }

        assertThat(entityManagerFactory.unwrap(SessionFactoryImplementor.class).getJdbcServices().getDialect())
                .isInstanceOf(MariaDBDialect.class);
    }

    @Test
    @DisplayName("ddl-auto로 만든 테이블은 모두 utf8mb4 콜레이션을 쓴다")
    void generatedTables_useUtf8mb4Collation() {
        List<String> collations = jdbcTemplate.queryForList(
                "select table_collation from information_schema.tables where table_schema = database()",
                String.class);

        assertThat(collations).isNotEmpty().allMatch(collation -> collation.startsWith("utf8mb4_"));
    }

    @Test
    @DisplayName("MariaDB 드라이버가 URL에 붙이는 DB 비밀번호를 기동 로그에 남기지 않는다")
    void startupLog_doesNotContainDbPassword(CapturedOutput output) {
        assertThat(output.getAll()).contains("HikariPool").doesNotContain(DB_PASSWORD);
    }
}
