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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.StreamSupport;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.jdbc.NonIncrementingPrimaryKeyColumn;
import org.geotools.jdbc.PrimaryKey;
import org.geotools.jdbc.PrimaryKeyColumn;
import org.geotools.jdbc.PrimaryKeyFinder;
import org.geotools.util.logging.Logging;

/**
 * Primary key finder for Apache Pinot tables.
 *
 * <p>This finder retrieves the primary key column from Pinot's Controller Admin API using the /schemas/{tableName}
 * endpoint. It extracts the "primaryKeyColumns" property and uses the first column as the primary key.
 *
 * <p>The strategy is: 1. Try to retrieve primary key from Pinot Controller Admin API /schemas/{tableName} 2. Fall back
 * to checking for columns with '_id' suffix or named 'id' (common convention) 3. Use the first column if no primary key
 * is found 4. Return a non-null primary key to avoid the "natural order" error
 */
public class PinotPrimaryKeyFinder extends PrimaryKeyFinder {

    protected static final Logger LOGGER = Logging.getLogger(PinotPrimaryKeyFinder.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final HttpClient httpClient;
    private String controllerUrl = "http://localhost:9000"; // Default controller URL

    public PinotPrimaryKeyFinder() {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * Sets the controller URL for API calls.
     *
     * @param controllerUrl the Pinot controller URL
     */
    public void setControllerUrl(String controllerUrl) {
        this.controllerUrl = controllerUrl;
    }

    /**
     * Retrieves the primary key column from Pinot Controller Admin API.
     *
     * @param tableName the name of the table
     * @return the primary key column names, or List.empty if not found
     */
    private List<String> getPrimaryKeyColumnsFromAPI(String tableName) {
        try {
            // Build the request
            String apiUrl = controllerUrl + "/schemas/" + tableName;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            // Send the request and get the response
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 200) {
                // Parse JSON response
                JsonNode root = OBJECT_MAPPER.readTree(response.body());
                JsonNode primaryKeyColumns = root.path("primaryKeyColumns");

                if (primaryKeyColumns.isArray() && !primaryKeyColumns.isEmpty()) {
                    List<String> primaryKeys = StreamSupport.stream(primaryKeyColumns.spliterator(), false)
                            .map(JsonNode::asText)
                            .toList();
                    LOGGER.log(Level.FINE, "Found primary keys from API for table {0}: {1}", new Object[] {
                        tableName, primaryKeys
                    });
                    return primaryKeys;
                }
            } else {
                LOGGER.log(
                        Level.FINE,
                        "Could not retrieve schema from API for table {0}, response code: {1}",
                        new Object[] {tableName, response.statusCode()});
            }
        } catch (IOException | InterruptedException e) {
            LOGGER.log(Level.FINE, "Error retrieving primary keys from API for table " + tableName, e);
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
