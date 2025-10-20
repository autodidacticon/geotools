/*
 *    GeoTools - The Open Source Java GIS Toolkit
 *    http://geotools.org
 *
 *    (C) 2025, Open Source Geospatial Foundation (OSGeo)
 *
 *    This library is free software; you can redistribute it and/or
 *    modify it under the terms of the GNU Lesser General Public
 *    License as published by the Free Software Foundation;
 *    version 2.1 of the License.
 *
 *    This library is distributed in the hope that it will be useful,
 *    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 *    Lesser General Public License for more details.
 */
package org.geotools.data.pinot;

import java.io.IOException;
import java.util.Map;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.jdbc.JDBCDataStoreFactory;
import org.geotools.jdbc.SQLDialect;

/** DataStoreFactory for Apache Pinot JDBC connections. */
public class PinotDataStoreFactory extends JDBCDataStoreFactory {

    /** parameter for database type */
    public static final Param DBTYPE = new Param("dbtype", String.class, "Type", true, "pinot");

    public static final Param BROKERS =
            new Param("brokers", String.class, "comma separated list of brokers", true, "localhost:8099");

    /** parameter for geometry encoding format */
    public static final Param GEOMETRY_FORMAT =
            new Param("geometryFormat", String.class, "Geometry storage format (WKT or WKB)", false, "WKB");

    @Override
    protected SQLDialect createSQLDialect(JDBCDataStore dataStore) {
        return new PinotDialectBasic(dataStore);
    }

    @Override
    protected JDBCDataStore createDataStoreInternal(JDBCDataStore dataStore, Map<String, ?> params) throws IOException {
        // Configure geometry format in the dialect
        String geometryFormat = (String) GEOMETRY_FORMAT.lookUp(params);
        if (dataStore.getSQLDialect() instanceof PinotDialectBasic dialect) {
            dialect.setUseWKB("WKB".equalsIgnoreCase(geometryFormat));
        }
        return super.createDataStoreInternal(dataStore, params);
    }

    @Override
    public String getDisplayName() {
        return "Apache Pinot";
    }

    @Override
    protected String getDriverClassName() {
        // Pinot JDBC driver class
        return "org.apache.pinot.client.PinotDriver";
    }

    @Override
    protected String getDatabaseID() {
        return (String) DBTYPE.sample;
    }

    @Override
    public String getDescription() {
        return "Apache Pinot JDBC Database";
    }

    @Override
    protected String getValidationQuery() {
        // A lightweight query usable for validation
        return "SELECT 1";
    }

    @Override
    protected void setupParameters(Map<String, Object> parameters) {
        super.setupParameters(parameters);
        parameters.put(DBTYPE.key, DBTYPE);
        // Pinot does not use schemas in the same way; make schema optional parameter removed
        parameters.remove(SCHEMA.key);
        parameters.remove(DATABASE.key);
        parameters.remove(FETCHSIZE.key);
        parameters.put(BROKERS.key, BROKERS);
        parameters.put(GEOMETRY_FORMAT.key, GEOMETRY_FORMAT);
    }

    @Override
    protected String getJDBCUrl(Map<String, ?> params) throws IOException {
        // Default URL pattern for Pinot JDBC is: jdbc:pinot://<host>:<port>/
        // Optionally Pinot supports query parameters; we leave them to user via url override or parameters extension.
        // jdbc url
        String host = (String) HOST.lookUp(params);
        Integer port = (Integer) PORT.lookUp(params);
        String brokers = (String) BROKERS.lookUp(params);

        return "jdbc:" + getDatabaseID() + "://" + host + ":" + port + "?brokers=" + brokers;
    }
}
