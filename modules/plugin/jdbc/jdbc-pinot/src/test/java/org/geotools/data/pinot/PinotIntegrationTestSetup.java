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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.teamraft.rdp.pinot.controller.ApiClient;
import com.teamraft.rdp.pinot.controller.ConfigSuccessResponse;
import com.teamraft.rdp.pinot.controller.JSON;
import com.teamraft.rdp.pinot.controller.Schema;
import com.teamraft.rdp.pinot.controller.client.SchemaApi;
import com.teamraft.rdp.pinot.controller.client.TableApi;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Properties;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.commons.dbcp.BasicDataSource;
import org.apache.pinot.tc.ApachePinotCluster;
import org.geotools.data.jdbc.datasource.DBCPDataSource;
import org.geotools.jdbc.JDBCDataStoreFactory;
import org.geotools.jdbc.JDBCTestSetup;
import org.testcontainers.containers.Network;

/** Integration test setup for Apache Pinot JDBC DataStore using testcontainers. */
public class PinotIntegrationTestSetup extends JDBCTestSetup {

    private static ApachePinotCluster cluster;
    private static final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(java.time.Duration.ofSeconds(30))
            .build();
    private String controllerUrl;
    String jdbcUrl;
    private SchemaApi schemaApi;
    private TableApi tableApi;
    private ObjectMapper objectMapper;

    @Override
    protected void initializeDatabase() throws Exception {
        // Start Pinot cluster if not already started
        if (cluster == null) {
            cluster = new ApachePinotCluster(
                    "zookeeper:3.9", "apachepinot/pinot:latest-21-openjdk", false, Network.newNetwork());
            cluster.start();
        }
        controllerUrl = String.format("http://localhost:%d", cluster.getControllerPort());
        jdbcUrl = String.format(
                "jdbc:pinot://localhost:%d?brokers=localhost:%d", cluster.getControllerPort(), cluster.getBrokerPort());

        // Initialize controller API client
        ApiClient controllerApiClient = new ApiClient();
        controllerApiClient.setBasePath(controllerUrl);

        schemaApi = new SchemaApi(controllerApiClient);
        tableApi = new TableApi(controllerApiClient);
        objectMapper = new JSON().getContext(null);
    }

    @Override
    protected void setUpData() throws Exception {
        // Set up both WKT and WKB tables
        setUpCitiesTable();
    }

    public void setUpCitiesTable() throws Exception {
        // Load schema from JSON file
        Schema schema = objectMapper.readValue(
                Path.of("src/test/resources/cities-schema.json").toFile(), Schema.class);

        // Create schema using API client
        ConfigSuccessResponse schemaResponse = schemaApi.addSchema(true, false, schema);
        System.out.println("Schema created successfully: " + schemaResponse.getStatus());

        // Load and create table configuration
        String tableConfig = Files.readString(Path.of("src/test/resources/cities-table-offline.json"));
        ConfigSuccessResponse tableResponse = tableApi.addTable(null, false, tableConfig);
        System.out.println("Table created successfully: " + tableResponse.getStatus());

        // Load data from cities.csv
        try {
            ingestCsvData("cities.csv", "cities_OFFLINE");
        } catch (Exception e) {
            System.err.println("Failed to ingest CSV data: " + e.getMessage());
        }
    }

    private void ingestCsvData(String csvFileName, String tableName) throws Exception {
        System.out.println("Starting CSV data ingestion for " + tableName + "...");

        // Read the CSV file
        Path csvPath = Path.of("src/test/resources/" + csvFileName);
        if (!Files.exists(csvPath)) {
            System.err.println("CSV file not found: " + csvPath);
            return;
        }
        ingestFromFile(csvPath, tableName);
    }

    private void ingestFromFile(Path csvPath, String tableName) throws Exception {
        System.out.println("Using /ingestFromFile endpoint for ingestion...");

        // Note: Using manual HTTP client for file ingestion due to URL encoding issues
        // with complex JSON in query parameters in the controller-client API.
        // The SchemaApi and TableApi are used successfully for schema/table creation.

        byte[] csvData = Files.readAllBytes(csvPath);
        String fileName = csvPath.getFileName().toString();

        // Create batch config
        String batchConfig = "{\"inputFormat\":\"csv\","
                + "\"recordReader.prop.header\":\"city_id,city_name,country,geometry,population,timestampInEpoch\","
                + "\"recordReader.prop.delimiter\":\",\"}";

        // Build multipart request following the pattern from pinot-http-client
        String boundary =
                "----WebKitFormBoundary" + UUID.randomUUID().toString().replace("-", "");

        StringBuilder bodyBuilder = new StringBuilder();

        // Add file part
        bodyBuilder.append("--").append(boundary).append("\r\n");
        bodyBuilder
                .append("Content-Disposition: form-data; name=\"file\"; filename=\"")
                .append(fileName)
                .append("\"\r\n");
        bodyBuilder.append("Content-Type: text/csv\r\n\r\n");

        byte[] header = bodyBuilder.toString().getBytes(StandardCharsets.UTF_8);
        byte[] footer = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);

        // Combine parts
        byte[] body = new byte[header.length + csvData.length + footer.length];
        System.arraycopy(header, 0, body, 0, header.length);
        System.arraycopy(csvData, 0, body, header.length, csvData.length);
        System.arraycopy(footer, 0, body, header.length + csvData.length, footer.length);

        // Build URL with query parameters
        String encodedBatchConfig = URLEncoder.encode(batchConfig, StandardCharsets.UTF_8);
        String url = controllerUrl + "/ingestFromFile?tableNameWithType=" + tableName + "&batchConfigMapStr="
                + encodedBatchConfig;

        // Create and send HTTP request
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() == 200) {
            System.out.println("CSV file ingested successfully via /ingestFromFile");
            System.out.println("Response: " + response.body());
        } else {
            System.err.println(
                    "IngestFromFile failed. Status: " + response.statusCode() + ", Response: " + response.body());
            throw new Exception("IngestFromFile returned status: " + response.statusCode());
        }
    }

    @Override
    public void tearDown() throws Exception {
        super.tearDown();
        if (cluster != null) {
            cluster.stop();
            cluster = null;
        }
    }

    @Override
    protected JDBCDataStoreFactory createDataStoreFactory() {
        return new PinotDataStoreFactory();
    }

    @Override
    protected Properties createOfflineFixture() {
        Properties fixture = new Properties();
        fixture.put("driver", "org.apache.pinot.client.PinotDriver");
        fixture.put(
                "url",
                String.format("jdbc:pinot://localhost:%s?brokers=localhost:%s", getControllerPort(), getBrokerPort()));
        fixture.put("host", "localhost");
        fixture.put("port", getControllerPort());
        // Pinot driver requires non-empty auth or will throw exception
        // Using dummy values for testing
        fixture.put("user", "admin");
        fixture.put("password", "admin");
        return fixture;
    }

    @Override
    protected Properties createExampleFixture() {
        return createOfflineFixture();
    }

    @Override
    protected DataSource createDataSource() throws IOException {
        Properties db = fixture;
        if (db == null) {
            db = createOfflineFixture();
        }

        // Update properties with actual ports from the running cluster
        if (cluster != null) {
            int brokerPort = cluster.getBrokerPort();
            int controllerPort = cluster.getControllerPort();

            String jdbcUrl =
                    String.format("jdbc:pinot://localhost:%d?brokers=localhost:%d", controllerPort, brokerPort);
            db.setProperty("url", jdbcUrl);
            db.setProperty("port", String.valueOf(brokerPort));
        }

        BasicDataSource dataSource = new BasicDataSource();
        dataSource.setDriverClassName(db.getProperty("driver"));
        dataSource.setUrl(db.getProperty("url"));
        dataSource.setUsername(db.getProperty("user", "admin"));
        dataSource.setPassword(db.getProperty("password", "admin"));

        dataSource.setPoolPreparedStatements(false);
        dataSource.setAccessToUnderlyingConnectionAllowed(true);
        dataSource.setMinIdle(1);
        dataSource.setMaxActive(4);
        dataSource.setMaxWait(5000);

        return new DBCPDataSource(dataSource);
    }

    @Override
    public boolean shouldRunTests(Connection cx) {
        // Check if Pinot cluster is running
        return cluster != null;
    }

    public String getControllerUrl() {
        return controllerUrl;
    }

    public static int getBrokerPort() {
        return cluster != null ? cluster.getBrokerPort() : 8099;
    }

    public static int getControllerPort() {
        return cluster != null ? cluster.getControllerPort() : 9000;
    }
}
