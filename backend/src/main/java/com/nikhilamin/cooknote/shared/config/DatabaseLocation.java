package com.nikhilamin.cooknote.shared.config;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Host, port and database name parsed from a PostgreSQL JDBC URL. Credentials, query parameters
 * and everything else are discarded, so instances are always safe to log.
 */
record DatabaseLocation(String host, int port, String database) {

    private static final int DEFAULT_PORT = 5432;
    private static final DatabaseLocation UNKNOWN = new DatabaseLocation("unknown", DEFAULT_PORT, "unknown");

    static DatabaseLocation fromJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:")) {
            return UNKNOWN;
        }
        try {
            URI uri = new URI(jdbcUrl.substring("jdbc:".length()));
            String host = uri.getHost() != null ? uri.getHost() : "unknown";
            int port = uri.getPort() > 0 ? uri.getPort() : DEFAULT_PORT;
            String path = uri.getPath();
            String database = path != null && path.length() > 1 ? path.substring(1) : "unknown";
            return new DatabaseLocation(host, port, database);
        } catch (URISyntaxException ex) {
            return UNKNOWN;
        }
    }

    String hostAndPort() {
        return host + ":" + port;
    }
}
