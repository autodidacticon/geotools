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

    public static final Param CONTROLLER = new Param(
            "controller", String.class, "Pinot controller URL for admin operations", false, "http://localhost:9000");

    @Override
    protected SQLDialect createSQLDialect(JDBCDataStore dataStore) {
        return new PinotDialectBasic(dataStore);
    }

    @Override
    protected JDBCDataStore createDataStoreInternal(JDBCDataStore dataStore, Map<String, ?> params) throws IOException {
        // Set custom primary key finder for Pinot
        PinotPrimaryKeyFinder primaryKeyFinder = new PinotPrimaryKeyFinder();

        // Configure controller URL if provided
        String controllerUrl = (String) CONTROLLER.lookUp(params);
        if (controllerUrl != null) {
            primaryKeyFinder.setControllerUrl(controllerUrl);
        }

        dataStore.setPrimaryKeyFinder(primaryKeyFinder);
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
        parameters.put(CONTROLLER.key, CONTROLLER);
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
