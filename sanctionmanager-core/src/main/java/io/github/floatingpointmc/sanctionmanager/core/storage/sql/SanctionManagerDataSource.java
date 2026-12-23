package io.github.floatingpointmc.sanctionmanager.core.storage.sql;

import io.github.floatingpointmc.sanctionmanager.api.credential.CredentialProvider;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Opens JDBC connections through {@link DriverManager}. Each call to
 * {@link #getConnection()} requests credentials from the configured provider.
 * The log writer and login timeout are shared DriverManager settings.
 */
public final class SanctionManagerDataSource implements DataSource {
    private final String jdbcUrl;
    private final CredentialProvider credentialProvider;

    /**
     * Stores the connection settings without opening a connection.
     *
     * @param jdbcUrl the URL passed to the JDBC driver
     * @param credentialProvider the provider used when credentials are omitted
     * @throws NullPointerException if either argument is null
     */
    public SanctionManagerDataSource(
            String jdbcUrl,
            CredentialProvider credentialProvider
    ) {
        this.jdbcUrl = Objects.requireNonNull(jdbcUrl, "jdbcUrl");
        this.credentialProvider = Objects.requireNonNull(
                credentialProvider, "credentialProvider"
        );
    }

    /**
     * Opens a connection using credentials supplied during this call.
     *
     * @return a new connection that the caller must close
     * @throws SQLException if the driver fails or the provider supplies no connection
     */
    @Override
    public Connection getConnection() throws SQLException {
        ConnectionHolder holder = new ConnectionHolder();

        credentialProvider.useCredential(credential -> {
            Objects.requireNonNull(credential, "credential");

            credential.usePassword(password -> {
                String passwordString = new String(password);

                try {
                    holder.connection = DriverManager.getConnection(
                            jdbcUrl,
                            credential.getUsername(),
                            passwordString
                    );
                } catch (SQLException e) {
                    holder.failure = e;
                }
            });
        });

        if (holder.failure != null) {
            throw holder.failure;
        }

        if (holder.connection == null) {
            throw new SQLException(
                    "CredentialProvider did not provide a connection"
            );
        }

        return holder.connection;
    }

    /**
     * Opens a connection with explicit credentials, bypassing the configured provider.
     *
     * @param username the database user
     * @param password the database password
     * @return a new connection that the caller must close
     * @throws SQLException if the driver cannot open the connection
     */
    @Override
    public Connection getConnection(String username, String password)
            throws SQLException {
        // 显式传入的凭据不经过 CredentialProvider
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    /**
     * Returns the shared JDBC log writer.
     */
    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return DriverManager.getLogWriter();
    }

    /**
     * Sets the shared JDBC log writer for all drivers.
     */
    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        DriverManager.setLogWriter(out);
    }

    /**
     * Sets the shared JDBC connection timeout in seconds.
     */
    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        DriverManager.setLoginTimeout(seconds);
    }

    /**
     * Returns the shared JDBC connection timeout in seconds.
     */
    @Override
    public int getLoginTimeout() throws SQLException {
        return DriverManager.getLoginTimeout();
    }

    /**
     * This data source has no parent logger.
     *
     * @throws SQLFeatureNotSupportedException always
     */
    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException(
                "Parent logger is not supported"
        );
    }

    /**
     * Returns this data source if it implements the requested interface.
     *
     * @throws SQLException if the requested interface is null or incompatible
     */
    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface != null && iface.isInstance(this)) {
            return iface.cast(this);
        }
        throw new SQLException("Not a wrapper for " + iface);
    }

    /**
     * Checks whether this data source is an instance of the requested type.
     */
    @Override
    public boolean isWrapperFor(Class<?> iface) {
        return iface != null && iface.isInstance(this);
    }

    private static final class ConnectionHolder {
        private Connection connection;
        private SQLException failure;
    }
}