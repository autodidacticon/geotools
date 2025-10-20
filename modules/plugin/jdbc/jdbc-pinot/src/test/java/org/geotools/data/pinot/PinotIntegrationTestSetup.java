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
    }

    @Override
    protected void setUpData() throws Exception {
        // Set up both WKT and WKB tables
        setUpWKTTable();
        setUpWKBTable();
    }

    public void setUpWKTTable() throws Exception {
        // Load schema and table configuration for WKT
        String schemaJson = Files.readString(Path.of("src/test/resources/cities-schema.json"));
        String tableConfig = Files.readString(Path.of("src/test/resources/cities-table-offline.json"));

        createSchemaAndTable(schemaJson, tableConfig, "WKT");

        // Load data from cities.csv
        try {
            ingestCsvData("cities.csv", "cities_OFFLINE");
        } catch (Exception e) {
            System.err.println("Failed to ingest WKT CSV data: " + e.getMessage());
        }
    }

    public void setUpWKBTable() throws Exception {
        // Load schema and table configuration for WKB
        String schemaJson = Files.readString(Path.of("src/test/resources/cities-wkb-schema.json"));
        String tableConfig = Files.readString(Path.of("src/test/resources/cities-wkb-table-offline.json"));

        createSchemaAndTable(schemaJson, tableConfig, "WKB");

        // Load data from cities-wkb.csv
        try {
            ingestCsvData("cities-wkb.csv", "citieswkb_OFFLINE");
        } catch (Exception e) {
            System.err.println("Failed to ingest WKB CSV data: " + e.getMessage());
        }
    }

    private void createSchemaAndTable(String schemaJson, String tableConfig, String type) throws Exception {
        // Create schema
        HttpRequest schemaRequest = HttpRequest.newBuilder()
                .uri(URI.create(controllerUrl + "/schemas"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(schemaJson))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(schemaRequest, HttpResponse.BodyHandlers.ofString());
            System.out.println(type + " Schema creation response: " + response.statusCode());
            if (response.statusCode() != 200) {
                System.err.println(type + " Schema creation response body: " + response.body());
            }
        } catch (Exception e) {
            System.err.println("Failed to create " + type + " schema: " + e.getMessage());
        }

        // Create table
        HttpRequest tableRequest = HttpRequest.newBuilder()
                .uri(URI.create(controllerUrl + "/tables"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(tableConfig))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(tableRequest, HttpResponse.BodyHandlers.ofString());
            System.out.println(type + " Table creation response: " + response.statusCode());
            if (response.statusCode() != 200) {
                System.err.println(type + " Table creation response body: " + response.body());
            }
        } catch (Exception e) {
            System.err.println("Failed to create " + type + " table: " + e.getMessage());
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

        // Create multipart form data manually since Java 11 HttpClient doesn't have built-in multipart support
        String boundary = "----FormBoundary" + System.currentTimeMillis();
        byte[] csvData = Files.readAllBytes(csvPath);

        String multipartBody =
                createMultipartBody(boundary, csvData, csvPath.getFileName().toString());

        // Build the URL with query parameters for Pinot ingestFromFile
        // Configure CSV reader to handle the datetime column properly
        String batchConfig = "{"
                + "\"inputFormat\":\"csv\","
                + "\"recordReader.prop.header\":\"city_id,city_name,country,geometry,population,timestampInEpoch\","
                + "\"recordReader.prop.delimiter\":\",\""
                + "}";
        String encodedBatchConfig = URLEncoder.encode(batchConfig, StandardCharsets.UTF_8);

        String ingestUrl = controllerUrl + "/ingestFromFile"
                + "?tableNameWithType=" + tableName
                + "&batchConfigMapStr=" + encodedBatchConfig;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(ingestUrl))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(multipartBody))
                .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            System.out.println("IngestFromFile response: " + response.statusCode());
            if (response.statusCode() == 200) {
                System.out.println("CSV file ingested successfully via /ingestFromFile");
                System.out.println("Response: " + response.body());
            } else {
                System.err.println("IngestFromFile failed. Response body: " + response.body());
                throw new Exception("IngestFromFile returned status: " + response.statusCode());
            }
        } catch (Exception e) {
            System.err.println("Error during /ingestFromFile request: " + e.getMessage());
            throw e;
        }
    }

    private String createMultipartBody(String boundary, byte[] fileData, String fileName) {
        StringBuilder sb = new StringBuilder();
        sb.append("--").append(boundary).append("\r\n");
        sb.append("Content-Disposition: form-data; name=\"file\"; filename=\"")
                .append(fileName)
                .append("\"\r\n");
        sb.append("Content-Type: text/csv\r\n");
        sb.append("\r\n");
        sb.append(new String(fileData));
        sb.append("\r\n");
        sb.append("--").append(boundary).append("--\r\n");
        return sb.toString();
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

    public static int getBrokerPort() {
        return cluster != null ? cluster.getBrokerPort() : 8099;
    }

    public static int getControllerPort() {
        return cluster != null ? cluster.getControllerPort() : 9000;
    }
}
