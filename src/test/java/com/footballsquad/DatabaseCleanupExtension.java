package com.footballsquad;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import javax.sql.DataSource;

public class DatabaseCleanupExtension implements BeforeEachCallback, Ordered {

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        var packageName = context.getRequiredTestClass().getPackageName();
        if (!packageName.equals("com.footballsquad.player")
                && !packageName.startsWith("com.footballsquad.player.")) {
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
        new JdbcTemplate(applicationContext.getBean(DataSource.class)).execute("TRUNCATE TABLE players CASCADE");
    }
}
