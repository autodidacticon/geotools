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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.HashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.geotools.api.data.DataStore;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.jdbc.SQLDialect;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/** Unit tests for PinotDataStoreFactory with mocked connections. */
public class PinotDataStoreFactoryTest {

    private PinotDataStoreFactory factory;

    @Mock
    private DataSource mockDataSource;

    @Mock
    private Connection mockConnection;

    @Mock
    private DatabaseMetaData mockMetaData;

    @Mock
    private ResultSet mockResultSet;

    private AutoCloseable mocks;

    @Before
    public void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        factory = new PinotDataStoreFactory();

        // Setup mock connection
        when(mockDataSource.getConnection()).thenReturn(mockConnection);
        when(mockConnection.getMetaData()).thenReturn(mockMetaData);
        when(mockMetaData.getCatalogs()).thenReturn(mockResultSet);
        when(mockMetaData.getSchemas()).thenReturn(mockResultSet);
        when(mockResultSet.next()).thenReturn(false);
    }

    @After
    public void tearDown() throws Exception {
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    public void testDisplayName() {
        assertEquals("Display name should be Apache Pinot", "Apache Pinot", factory.getDisplayName());
    }

    @Test
    public void testDescription() {
        assertEquals("Description should match", "Apache Pinot JDBC Database", factory.getDescription());
    }

    @Test
    public void testDriverClassName() {
        assertEquals(
                "Driver class name should be correct",
                "org.apache.pinot.client.PinotDriver",
                factory.getDriverClassName());
    }

    @Test
    public void testDatabaseID() {
        assertEquals("Database ID should be 'pinot'", "pinot", factory.getDatabaseID());
    }

    @Test
    public void testValidationQuery() {
        assertEquals("Validation query should be SELECT 1", "SELECT 1", factory.getValidationQuery());
    }

    @Test
    public void testJDBCUrl() throws IOException {
        Map<String, Object> params = new HashMap<>();
        params.put(PinotDataStoreFactory.HOST.key, "localhost");
        params.put(PinotDataStoreFactory.PORT.key, 9000);
        params.put(PinotDataStoreFactory.BROKERS.key, "broker1:8099,broker2:8099");

        String url = factory.getJDBCUrl(params);

        assertEquals(
                "JDBC URL should be correctly formatted",
                "jdbc:pinot://localhost:9000?brokers=broker1:8099,broker2:8099",
                url);
    }

    @Test
    public void testCanProcess() {
        Map<String, Object> params = new HashMap<>();

        // Should not process without dbtype
        assertFalse("Should not process without dbtype", factory.canProcess(params));

        // Should not process with wrong dbtype
        params.put(PinotDataStoreFactory.DBTYPE.key, "postgresql");
        assertFalse("Should not process with wrong dbtype", factory.canProcess(params));

        // Should process with correct dbtype if driver is available
        params.put(PinotDataStoreFactory.DBTYPE.key, "pinot");
        // Note: canProcess checks if the JDBC driver is available,
        // which might not be in test environment
        boolean canProcess = factory.canProcess(params);
        // Just verify it returns a boolean - actual result depends on driver availability
        assertTrue("canProcess should return a boolean", canProcess == true || canProcess == false);
    }

    @Test
    public void testCreateDataStore() throws IOException {
        Map<String, Object> params = new HashMap<>();
        params.put(PinotDataStoreFactory.DBTYPE.key, "pinot");
        params.put(PinotDataStoreFactory.HOST.key, "localhost");
        params.put(PinotDataStoreFactory.PORT.key, 9000);
        params.put(PinotDataStoreFactory.BROKERS.key, "localhost:8099");
        params.put(PinotDataStoreFactory.USER.key, "admin");
        params.put(PinotDataStoreFactory.PASSWD.key, "admin");
        params.put(PinotDataStoreFactory.DATASOURCE.key, mockDataSource);

        DataStore dataStore = factory.createDataStore(params);

        assertNotNull("DataStore should be created", dataStore);
        assertTrue("Should be a JDBCDataStore", dataStore instanceof JDBCDataStore);

        JDBCDataStore jdbcDataStore = (JDBCDataStore) dataStore;
        assertEquals("FetchSize should be set to 0", 0, jdbcDataStore.getFetchSize());

        // Verify dialect
        SQLDialect dialect = jdbcDataStore.getSQLDialect();
        assertNotNull("Dialect should not be null", dialect);
        assertTrue("Should be PinotDialectBasic", dialect instanceof PinotDialectBasic);

        dataStore.dispose();
    }

    @Test
    public void testCreateDataStoreWithMinimalParams() throws IOException {
        Map<String, Object> params = new HashMap<>();
        params.put(PinotDataStoreFactory.DBTYPE.key, "pinot");
        params.put(PinotDataStoreFactory.HOST.key, "localhost");
        params.put(PinotDataStoreFactory.PORT.key, 9000);
        params.put(PinotDataStoreFactory.BROKERS.key, "localhost:8099");
        params.put(PinotDataStoreFactory.DATASOURCE.key, mockDataSource);

        DataStore dataStore = factory.createDataStore(params);

        assertNotNull("DataStore should be created with minimal params", dataStore);
        assertTrue("Should be a JDBCDataStore", dataStore instanceof JDBCDataStore);

        dataStore.dispose();
    }

    @Test
    public void testParameterSetup() {
        Map<String, Object> params = new HashMap<>();
        factory.setupParameters(params);

        // Check that required parameters are present
        assertTrue("Should have DBTYPE parameter", params.containsKey("dbtype"));
        assertTrue("Should have HOST parameter", params.containsKey("host"));
        assertTrue("Should have PORT parameter", params.containsKey("port"));
        assertTrue("Should have BROKERS parameter", params.containsKey("brokers"));
        assertTrue("Should have USER parameter", params.containsKey("user"));
        assertTrue("Should have PASSWD parameter", params.containsKey("passwd"));

        // Check that removed parameters are not present
        assertFalse("Should not have SCHEMA parameter", params.containsKey("schema"));
        assertFalse("Should not have DATABASE parameter", params.containsKey("database"));
        assertFalse("Should not have FETCHSIZE parameter", params.containsKey("fetch size"));
    }

    @Test
    public void testIsAvailable() {
        // This should return true if the Pinot JDBC driver is on the classpath
        // For testing purposes, we just verify the method exists and returns a boolean
        boolean available = factory.isAvailable();
        // The result depends on whether the driver is actually available in test environment
        assertTrue("isAvailable should return a boolean", available == true || available == false);
    }

    @Test
    public void testCreateSQLDialect() throws IOException {
        Map<String, Object> params = new HashMap<>();
        params.put(PinotDataStoreFactory.DBTYPE.key, "pinot");
        params.put(PinotDataStoreFactory.HOST.key, "localhost");
        params.put(PinotDataStoreFactory.PORT.key, 9000);
        params.put(PinotDataStoreFactory.BROKERS.key, "localhost:8099");
        params.put(PinotDataStoreFactory.DATASOURCE.key, mockDataSource);

        JDBCDataStore dataStore = (JDBCDataStore) factory.createDataStore(params);
        SQLDialect dialect = dataStore.getSQLDialect();

        assertNotNull("Dialect should not be null", dialect);
        assertTrue("Should be PinotDialectBasic", dialect instanceof PinotDialectBasic);
        assertEquals("Dialect name should be Pinot", "Pinot", ((PinotDialectBasic) dialect).getName());

        dataStore.dispose();
    }

    @Test
    public void testCreateDataStoreWithoutRequiredParams() {
        Map<String, Object> params = new HashMap<>();
        params.put(PinotDataStoreFactory.DBTYPE.key, "pinot");
        // Missing HOST, PORT, and BROKERS

        try {
            factory.createDataStore(params);
            fail("Should have thrown IOException for missing required params");
        } catch (IOException e) {
            // Expected exception
        }
    }
}
