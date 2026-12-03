package demo.ai.reminder.monitoring;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import demo.ai.reminder.domain.user.User;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@SpringBootTest
class DatabaseErrorMetricsTest {

    private static final String LOCK_ROW = "select * from db_error_lock_test where id = 1 for update";

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("DB에 연결할 수 없으면 connection으로 센다")
    void record_whenDatabaseIsUnreachable_countsConnection() {
        try (HikariDataSource unreachable = pool("jdbc:mysql://localhost:1/reminder")) {
            Throwable error = catchThrowable(unreachable::getConnection);

            new DatabaseErrorMetrics(registry, unreachable).record(new IllegalStateException(error));
        }

        assertOnlyCounted("connection");
    }

    @Test
    @DisplayName("커넥션을 모두 쓰고 있어 획득 시간이 초과되면 pool로 센다")
    void record_whenPoolIsExhausted_countsPool() throws SQLException {
        try (HikariDataSource exhausted = pool(dataSource.getJdbcUrl()); Connection ignored = exhausted.getConnection()) {
            Throwable error = catchThrowable(exhausted::getConnection);

            new DatabaseErrorMetrics(registry, exhausted).record(new IllegalStateException(error));
        }

        assertOnlyCounted("pool");
    }

    @Test
    @DisplayName("락 대기 시간이 초과되면 lock으로 센다")
    void record_whenLockWaitTimesOut_countsLock() throws SQLException {
        try (Connection holder = dataSource.getConnection(); Statement statement = holder.createStatement()) {
            statement.execute("create table db_error_lock_test (id bigint primary key)");
            try {
                statement.execute("insert into db_error_lock_test values (1)");
                holder.setAutoCommit(false);
                statement.execute(LOCK_ROW);

                Throwable error = catchThrowable(this::lockRowWithShortTimeout);

                new DatabaseErrorMetrics(registry, dataSource).record(error);
                holder.rollback();
            } finally {
                holder.setAutoCommit(true);
                statement.execute("drop table db_error_lock_test");
            }
        }

        assertOnlyCounted("lock");
    }

    @Test
    @DisplayName("데드락 오류 코드는 lock으로 센다")
    void record_whenDeadlock_countsLock() {
        new DatabaseErrorMetrics(registry, dataSource).record(new SQLException("Deadlock found", "40001", 1213));

        assertOnlyCounted("lock");
    }

    @Test
    @DisplayName("쿼리 실행에 실패하면 query로 센다")
    void record_whenQueryFails_countsQuery() {
        Throwable error = catchThrowable(() ->
                entityManager.createNativeQuery("select missing_column from users", User.class).getResultList());

        new DatabaseErrorMetrics(registry, dataSource).record(error);

        assertOnlyCounted("query");
    }

    @Test
    @DisplayName("DB와 관계없는 예외는 세지 않는다")
    void record_whenErrorIsNotFromDatabase_countsNothing() {
        new DatabaseErrorMetrics(registry, dataSource).record(new IllegalStateException("not a database error"));

        assertThat(count("connection") + count("pool") + count("lock") + count("query")).isZero();
    }

    private void lockRowWithShortTimeout() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            entityManager.createNativeQuery("set innodb_lock_wait_timeout = 1").executeUpdate();
            try {
                entityManager.createNativeQuery(LOCK_ROW).getResultList();
            } finally {
                entityManager.createNativeQuery("set innodb_lock_wait_timeout = default").executeUpdate();
            }
        });
    }

    private HikariDataSource pool(String jdbcUrl) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl);
        config.setUsername(dataSource.getUsername());
        config.setPassword(dataSource.getPassword());
        config.setMaximumPoolSize(1);
        config.setConnectionTimeout(1000);
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    private void assertOnlyCounted(String type) {
        assertThat(count(type)).isEqualTo(1);
        assertThat(count("connection") + count("pool") + count("lock") + count("query")).isEqualTo(1);
    }

    private double count(String type) {
        return registry.get(DatabaseErrorMetrics.DB_ERRORS).tag(DatabaseErrorMetrics.TYPE, type).counter().count();
    }
}
