package com.gullygroom.operations;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/** Forked only against OperationsTest's disposable PostgreSQL. */
public final class RetentionWorkerFixture {
    public static void main(String[] args) throws Exception {
        var ds = new DriverManagerDataSource(System.getenv("FIXTURE_URL"),
            System.getenv("FIXTURE_USER"), System.getenv("FIXTURE_PASSWORD"));
        var db = new JdbcTemplate(ds);
        var access = new SalonAccess(db);
        var manager = new DataSourceTransactionManager(ds) {
            @Override protected void doCommit(DefaultTransactionStatus status) {
                if ("crash".equals(args[0]) && access.exists("""
                    select from retention_jobs j join booking_inbox b on b.visit=j.visit
                    where j.visit=? and j.kind='REVIEW' and j.status='DONE' and b.event='REVIEW'
                    """, UUID.fromString(args[1]))) {
                    // Stop after both writes, before the transaction becomes durable.
                    Runtime.getRuntime().halt(73);
                }
                super.doCommit(status);
            }
        };
        var worker = new Retention(access, new TransactionTemplate(manager), new BookingReadiness(access), 7);
        db.execute("select 1");
        System.out.println("WORKER_READY");
        if (System.in.read() != 1) throw new IllegalStateException("No start signal");
        worker.dispatch();
    }
}
