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

import com.teamraft.rdp.pinot.controller.ApiClient;
import com.teamraft.rdp.pinot.controller.Schema;
import com.teamraft.rdp.pinot.controller.client.SchemaApi;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.jdbc.NonIncrementingPrimaryKeyColumn;
import org.geotools.jdbc.PrimaryKey;
import org.geotools.jdbc.PrimaryKeyColumn;
import org.geotools.jdbc.PrimaryKeyFinder;
import org.geotools.util.logging.Logging;

/**
 * Primary key finder for Apache Pinot tables.
 *
 * <p>This finder retrieves the primary key column from Pinot's Controller Admin API using the SchemaApi. It extracts
 * the "primaryKeyColumns" property and uses those columns as the primary key.
 *
 * <p>The strategy is: 1. Try to retrieve primary key from Pinot Controller Admin API via SchemaApi 2. Use a dummy
 * primary key if not found to avoid the "natural order" error
 */
public class PinotPrimaryKeyFinder extends PrimaryKeyFinder {

    protected static final Logger LOGGER = Logging.getLogger(PinotPrimaryKeyFinder.class);
    private final SchemaApi schemaApi;

    public PinotPrimaryKeyFinder() {
        this(new ApiClient());
    }

    public PinotPrimaryKeyFinder(ApiClient apiClient) {
        this.schemaApi = new SchemaApi(apiClient);
    }

    /**
     * Sets the controller URL for API calls.
     *
     * @param controllerUrl the Pinot controller URL
     */
    public void setControllerUrl(String controllerUrl) {
        schemaApi.getApiClient().setBasePath(controllerUrl);
    }

    /**
     * Retrieves the primary key columns from Pinot Controller Admin API using SchemaApi.
     *
     * @param tableName the name of the table
     * @return the primary key column names, or empty list if not found
     */
    private List<String> getPrimaryKeyColumnsFromAPI(String tableName) {
        try {
            Schema schema = schemaApi.getSchema(tableName);
            List<String> primaryKeyColumns = schema.getPrimaryKeyColumns();

            if (primaryKeyColumns != null && !primaryKeyColumns.isEmpty()) {
                LOGGER.log(Level.FINE, "Found primary keys from API for table {0}: {1}", new Object[] {
                    tableName, primaryKeyColumns
                });
                return primaryKeyColumns;
            }
        } catch (com.teamraft.rdp.pinot.controller.ApiException e) {
            LOGGER.log(Level.FINE, "Could not retrieve schema from API for table {0}, error: {1}", new Object[] {
                tableName, e.getMessage()
            });
        }
        return List.of();
    }

    @Override
    public PrimaryKey getPrimaryKey(JDBCDataStore store, String databaseSchema, String tableName, Connection cx) {

        LOGGER.log(Level.FINE, "Looking up primary keys for Pinot table: {0}", tableName);

        List<String> apiPrimaryKeys = getPrimaryKeyColumnsFromAPI(tableName);
        ArrayList<PrimaryKeyColumn> pkColumns = new ArrayList<>();
        if (apiPrimaryKeys != null) {
            apiPrimaryKeys.forEach(pk -> pkColumns.add(new NonIncrementingPrimaryKeyColumn(pk, String.class)));
            PrimaryKey pk = new PrimaryKey(tableName, pkColumns);
            LOGGER.log(Level.FINE, "Primary key for table {0}: {1}", new Object[] {tableName, pk});
            return pk;
        }
        pkColumns.add(new NonIncrementingPrimaryKeyColumn("1", String.class));
        return new PrimaryKey(tableName, pkColumns);
    }
}
