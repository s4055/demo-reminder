package demo.ai.reminder.monitoring;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

@Component
public class DatabaseErrorMetrics {

    public static final String DB_ERRORS = "reminder.db.errors";
    public static final String TYPE = "type";

    private static final String CONNECTION_SQL_STATE_PREFIX = "08";
    private static final int MYSQL_LOCK_WAIT_TIMEOUT = 1205;
    private static final int MYSQL_DEADLOCK = 1213;
    private static final Set<Integer> LOCK_ERROR_CODES = Set.of(MYSQL_LOCK_WAIT_TIMEOUT, MYSQL_DEADLOCK);

    private final HikariDataSource dataSource;
    private final Map<ErrorType, Counter> counters = new EnumMap<>(ErrorType.class);

    public DatabaseErrorMetrics(MeterRegistry registry, HikariDataSource dataSource) {
        this.dataSource = dataSource;
        for (ErrorType type : ErrorType.values()) {
            counters.put(type, Counter.builder(DB_ERRORS)
                    .description("Unhandled database errors by type")
                    .tag(TYPE, type.name().toLowerCase(Locale.ROOT))
                    .register(registry));
        }
    }

    public void record(Throwable error) {
        Stream.iterate(error, Objects::nonNull, Throwable::getCause)
                .filter(SQLException.class::isInstance)
                .map(SQLException.class::cast)
                .findFirst()
                .map(this::classify)
                .ifPresent(type -> counters.get(type).increment());
    }

    private ErrorType classify(SQLException error) {
        if (error.getSQLState() != null && error.getSQLState().startsWith(CONNECTION_SQL_STATE_PREFIX)) {
            return ErrorType.CONNECTION;
        }
        if (error instanceof SQLTransientConnectionException) {
            return hasOpenConnections() ? ErrorType.POOL : ErrorType.CONNECTION;
        }
        return LOCK_ERROR_CODES.contains(error.getErrorCode()) ? ErrorType.LOCK : ErrorType.QUERY;
    }

    private boolean hasOpenConnections() {
        HikariPoolMXBean pool = dataSource.getHikariPoolMXBean();
        return pool != null && pool.getTotalConnections() > 0;
    }

    private enum ErrorType {
        CONNECTION, POOL, LOCK, QUERY
    }
}
