package pl.warehousemanager.repository;

import java.sql.Connection;
import java.sql.SQLException;

/** Work done with the connection of one transaction, see {@link TransactionRunner}. */
@FunctionalInterface
public interface SqlWork<T> {

    /** Runs the work; an exception rolls the transaction back. */
    T execute(Connection connection) throws SQLException;
}
