package com.footballsquad;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import javax.sql.DataSource;
import java.util.stream.Collectors;

public class DatabaseCleanupExtension implements BeforeEachCallback, Ordered {

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        var packageName = context.getRequiredTestClass().getPackageName();
        if (!packageName.equals("com.footballsquad") && !packageName.startsWith("com.footballsquad.")) {
            return;
        }
        ApplicationContext applicationContext;
        try {
            applicationContext = SpringExtension.getApplicationContext(context);
        } catch (IllegalStateException exception) {
            return;
        }
        if (!applicationContext.containsBean("dataSource")) {
            return;
        }
        var jdbcTemplate = new JdbcTemplate(applicationContext.getBean(DataSource.class));
        var tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE' "
                        + "AND table_name <> 'flyway_schema_history'",
                String.class
        );
        if (tables.isEmpty()) {
            return;
        }
        var tableList = tables.stream()
                .map(table -> "\"" + table.replace("\"", "\"\"") + "\"")
                .collect(Collectors.joining(", "));
        jdbcTemplate.execute("TRUNCATE TABLE " + tableList + " RESTART IDENTITY CASCADE");
    }
}
