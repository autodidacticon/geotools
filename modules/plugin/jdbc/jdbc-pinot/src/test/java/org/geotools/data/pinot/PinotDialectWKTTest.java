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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.feature.type.GeometryDescriptor;
import org.geotools.api.referencing.FactoryException;
import org.geotools.feature.simple.SimpleFeatureTypeBuilder;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.referencing.CRS;
import org.geotools.util.factory.Hints;
import org.junit.Before;
import org.junit.Test;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.io.WKBWriter;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

/** Unit tests for PinotDialectBasic focusing on geometry encoding/decoding and SQL generation. */
public class PinotDialectWKTTest {

    private PinotDialectBasic dialect;
    private GeometryFactory geometryFactory;

    @Mock
    private JDBCDataStore mockDataStore;

    @Mock
    private Connection mockConnection;

    @Mock
    private ResultSet mockResultSet;

    private AutoCloseable mocks;

    @Before
    public void setUp() throws Exception {
        mocks = MockitoAnnotations.openMocks(this);
        geometryFactory = new GeometryFactory();
        dialect = new PinotDialectBasic(mockDataStore);
        dialect.setUseWKB(false);
    }

    @Test
    public void testGetName() {
        assertEquals("Dialect name should be Pinot", "Pinot", dialect.getName());
    }

    @Test
    public void testEncodeGeometryValue() throws IOException {
        // Test Point encoding
        Point point = geometryFactory.createPoint(new Coordinate(10.5, 20.3));
        StringBuffer sql = new StringBuffer();
        dialect.encodeGeometryValue(point, 2, 4326, sql);
        assertEquals(
                "Point should be encoded as WKT with ST_GeomFromText",
                "ST_GeomFromText('POINT (10.5 20.3)', 4326)",
                sql.toString());

        // Test LineString encoding
        LineString line = geometryFactory.createLineString(
                new Coordinate[] {new Coordinate(0, 0), new Coordinate(1, 1), new Coordinate(2, 2)});
        sql = new StringBuffer();
        dialect.encodeGeometryValue(line, 2, 4326, sql);
        assertEquals(
                "LineString should be encoded as WKT",
                "ST_GeomFromText('LINESTRING (0 0, 1 1, 2 2)', 4326)",
                sql.toString());

        // Test Polygon encoding
        Polygon polygon = geometryFactory.createPolygon(geometryFactory.createLinearRing(new Coordinate[] {
            new Coordinate(0, 0),
            new Coordinate(10, 0),
            new Coordinate(10, 10),
            new Coordinate(0, 10),
            new Coordinate(0, 0)
        }));
        sql = new StringBuffer();
        dialect.encodeGeometryValue(polygon, 2, 4326, sql);
        assertTrue("Polygon should be encoded as WKT", sql.toString().startsWith("ST_GeomFromText('POLYGON"));

        // Test null geometry
        sql = new StringBuffer();
        dialect.encodeGeometryValue(null, 2, 4326, sql);
        assertEquals("Null geometry should encode as NULL", "NULL", sql.toString());

        // Test empty geometry
        Point emptyPoint = geometryFactory.createPoint((Coordinate) null);
        sql = new StringBuffer();
        dialect.encodeGeometryValue(emptyPoint, 2, 4326, sql);
        assertEquals("Empty geometry should encode as NULL", "NULL", sql.toString());
    }

    @Test
    public void testDecodeGeometryValue() throws IOException, SQLException, FactoryException {
        // Create a mock GeometryDescriptor
        SimpleFeatureTypeBuilder builder = new SimpleFeatureTypeBuilder();
        builder.setName("test");
        builder.setCRS(CRS.decode("EPSG:4326"));
        builder.add("geom", Point.class);
        SimpleFeatureType featureType = builder.buildFeatureType();
        GeometryDescriptor descriptor = featureType.getGeometryDescriptor();

        // Test Point decoding
        when(mockResultSet.getString("geometry")).thenReturn("POINT(10.5 20.3)");
        Geometry geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded geometry should not be null", geom);
        assertTrue("Should be a Point", geom instanceof Point);
        Point point = (Point) geom;
        assertEquals("X coordinate should match", 10.5, point.getX(), 0.001);
        assertEquals("Y coordinate should match", 20.3, point.getY(), 0.001);

        // Test LineString decoding
        when(mockResultSet.getString("geometry")).thenReturn("LINESTRING(0 0, 1 1, 2 2)");
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded linestring should not be null", geom);
        assertTrue("Should be a LineString", geom instanceof LineString);
        LineString line = (LineString) geom;
        assertEquals("Should have 3 coordinates", 3, line.getNumPoints());

        // Test Polygon decoding
        when(mockResultSet.getString("geometry")).thenReturn("POLYGON((0 0, 10 0, 10 10, 0 10, 0 0))");
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded polygon should not be null", geom);
        assertTrue("Should be a Polygon", geom instanceof Polygon);
        Polygon polygon = (Polygon) geom;
        assertEquals(
                "Should have 5 coordinates in outer ring",
                5,
                polygon.getExteriorRing().getNumPoints());

        // Test null WKT
        when(mockResultSet.getString("geometry")).thenReturn(null);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for null WKT", geom);

        // Test empty WKT
        when(mockResultSet.getString("geometry")).thenReturn("");
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for empty WKT", geom);

        // Test whitespace-only WKT
        when(mockResultSet.getString("geometry")).thenReturn("   ");
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for whitespace-only WKT", geom);
    }

    @Test
    public void testDecodeGeometryValueInvalidWKT() throws SQLException, FactoryException {
        SimpleFeatureTypeBuilder builder = new SimpleFeatureTypeBuilder();
        builder.setName("test");
        builder.setCRS(CRS.decode("EPSG:4326"));
        builder.add("geom", Point.class);
        SimpleFeatureType featureType = builder.buildFeatureType();
        GeometryDescriptor descriptor = featureType.getGeometryDescriptor();

        // Test invalid WKT
        when(mockResultSet.getString("geometry")).thenReturn("INVALID WKT");
        try {
            dialect.decodeGeometryValue(
                    descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
            fail("Should have thrown IOException for invalid WKT");
        } catch (IOException e) {
            // Expected exception
        }
    }

    @Test
    public void testEncodeGeometryEnvelope() {
        StringBuffer sql = new StringBuffer();
        dialect.encodeGeometryEnvelope("test_table", "geom_column", sql);

        // Now the dialect directly encodes the column name without ST_AsText
        assertEquals("Should directly encode column name", "\"geom_column\"", sql.toString());
    }

    @Test
    public void testDecodeGeometryEnvelope() throws SQLException, IOException {
        // Test with valid polygon envelope
        when(mockResultSet.getString(1)).thenReturn("POLYGON((0 0, 10 0, 10 10, 0 10, 0 0))");
        Envelope envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null", envelope);
        assertEquals("Min X should be 0", 0.0, envelope.getMinX(), 0.001);
        assertEquals("Min Y should be 0", 0.0, envelope.getMinY(), 0.001);
        assertEquals("Max X should be 10", 10.0, envelope.getMaxX(), 0.001);
        assertEquals("Max Y should be 10", 10.0, envelope.getMaxY(), 0.001);

        // Test with point (envelope is the point itself)
        when(mockResultSet.getString(1)).thenReturn("POINT(5 5)");
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Point envelope should not be null", envelope);
        assertEquals("Min X should be 5", 5.0, envelope.getMinX(), 0.001);
        assertEquals("Min Y should be 5", 5.0, envelope.getMinY(), 0.001);
        assertEquals("Max X should be 5", 5.0, envelope.getMaxX(), 0.001);
        assertEquals("Max Y should be 5", 5.0, envelope.getMaxY(), 0.001);

        // Test with null WKT
        when(mockResultSet.getString(1)).thenReturn(null);
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null for null WKT", envelope);
        assertTrue("Envelope should be empty for null WKT", envelope.isNull());

        // Test with empty WKT
        when(mockResultSet.getString(1)).thenReturn("");
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null for empty WKT", envelope);
        assertTrue("Envelope should be empty for empty WKT", envelope.isNull());
    }

    @Test
    public void testEncodeColumnName() {
        StringBuffer sql = new StringBuffer();

        // Test simple column name
        dialect.encodeColumnName(null, "column1", sql);
        assertEquals("Should quote column name", "\"column1\"", sql.toString());

        // Test column name with special characters
        sql = new StringBuffer();
        dialect.encodeColumnName(null, "column-name", sql);
        assertEquals("Should quote column name with special chars", "\"column-name\"", sql.toString());

        // Test with prefix (schema)
        sql = new StringBuffer();
        dialect.encodeColumnName("schema", "column1", sql);
        assertEquals("Should include schema prefix", "\"schema\".\"column1\"", sql.toString());
    }

    @Test
    public void testEncodeTableName() {
        StringBuffer sql = new StringBuffer();

        // Test simple table name
        dialect.encodeTableName("table1", sql);
        assertEquals("Should quote table name", "\"table1\"", sql.toString());

        // Test table name with special characters
        sql = new StringBuffer();
        dialect.encodeTableName("table-name", sql);
        assertEquals("Should quote table name with special chars", "\"table-name\"", sql.toString());
    }

    // WKB Format Tests

    @Test
    public void testEncodeGeometryValueWKB() throws IOException {
        // Switch to WKB mode
        dialect.setUseWKB(true);

        // Test Point encoding
        Point point = geometryFactory.createPoint(new Coordinate(10.5, 20.3));
        StringBuffer sql = new StringBuffer();
        dialect.encodeGeometryValue(point, 2, 4326, sql);
        assertTrue(
                "Point should be encoded as WKB with ST_GeomFromWKB",
                sql.toString().startsWith("ST_GeomFromWKB(0x"));
        assertTrue("Should include SRID", sql.toString().endsWith(", 4326)"));

        // Test LineString encoding
        LineString line = geometryFactory.createLineString(
                new Coordinate[] {new Coordinate(0, 0), new Coordinate(1, 1), new Coordinate(2, 2)});
        sql = new StringBuffer();
        dialect.encodeGeometryValue(line, 2, 4326, sql);
        assertTrue("LineString should be encoded as WKB", sql.toString().startsWith("ST_GeomFromWKB(0x"));

        // Test Polygon encoding
        Polygon polygon = geometryFactory.createPolygon(geometryFactory.createLinearRing(new Coordinate[] {
            new Coordinate(0, 0),
            new Coordinate(10, 0),
            new Coordinate(10, 10),
            new Coordinate(0, 10),
            new Coordinate(0, 0)
        }));
        sql = new StringBuffer();
        dialect.encodeGeometryValue(polygon, 2, 4326, sql);
        assertTrue("Polygon should be encoded as WKB", sql.toString().startsWith("ST_GeomFromWKB(0x"));

        // Test null geometry
        sql = new StringBuffer();
        dialect.encodeGeometryValue(null, 2, 4326, sql);
        assertEquals("Null geometry should encode as NULL", "NULL", sql.toString());

        // Test empty geometry
        Point emptyPoint = geometryFactory.createPoint((Coordinate) null);
        sql = new StringBuffer();
        dialect.encodeGeometryValue(emptyPoint, 2, 4326, sql);
        assertEquals("Empty geometry should encode as NULL", "NULL", sql.toString());
    }

    @Test
    public void testDecodeGeometryValueWKB() throws IOException, SQLException, FactoryException {
        // Switch to WKB mode
        dialect.setUseWKB(true);

        // Create a mock GeometryDescriptor
        SimpleFeatureTypeBuilder builder = new SimpleFeatureTypeBuilder();
        builder.setName("test");
        builder.setCRS(CRS.decode("EPSG:4326"));
        builder.add("geom", Point.class);
        SimpleFeatureType featureType = builder.buildFeatureType();
        GeometryDescriptor descriptor = featureType.getGeometryDescriptor();

        // Test Point decoding
        Point expectedPoint = geometryFactory.createPoint(new Coordinate(10.5, 20.3));
        byte[] wkb = new WKBWriter().write(expectedPoint);
        when(mockResultSet.getBytes("geometry")).thenReturn(wkb);
        Geometry geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded geometry should not be null", geom);
        assertTrue("Should be a Point", geom instanceof Point);
        Point point = (Point) geom;
        assertEquals("X coordinate should match", 10.5, point.getX(), 0.001);
        assertEquals("Y coordinate should match", 20.3, point.getY(), 0.001);

        // Test LineString decoding
        LineString expectedLine = geometryFactory.createLineString(
                new Coordinate[] {new Coordinate(0, 0), new Coordinate(1, 1), new Coordinate(2, 2)});
        wkb = new WKBWriter().write(expectedLine);
        when(mockResultSet.getBytes("geometry")).thenReturn(wkb);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded linestring should not be null", geom);
        assertTrue("Should be a LineString", geom instanceof LineString);
        LineString line = (LineString) geom;
        assertEquals("Should have 3 coordinates", 3, line.getNumPoints());

        // Test Polygon decoding
        Polygon expectedPolygon = geometryFactory.createPolygon(geometryFactory.createLinearRing(new Coordinate[] {
            new Coordinate(0, 0),
            new Coordinate(10, 0),
            new Coordinate(10, 10),
            new Coordinate(0, 10),
            new Coordinate(0, 0)
        }));
        wkb = new WKBWriter().write(expectedPolygon);
        when(mockResultSet.getBytes("geometry")).thenReturn(wkb);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());

        assertNotNull("Decoded polygon should not be null", geom);
        assertTrue("Should be a Polygon", geom instanceof Polygon);
        Polygon polygon = (Polygon) geom;
        assertEquals(
                "Should have 5 coordinates in outer ring",
                5,
                polygon.getExteriorRing().getNumPoints());

        // Test null WKB
        when(mockResultSet.getBytes("geometry")).thenReturn(null);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for null WKB", geom);

        // Test empty WKB
        when(mockResultSet.getBytes("geometry")).thenReturn(new byte[0]);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for empty WKB", geom);
    }

    @Test
    public void testDecodeGeometryEnvelopeWKB() throws SQLException, IOException {
        // Switch to WKB mode
        dialect.setUseWKB(true);

        // Test with valid polygon envelope
        Polygon expectedPolygon = geometryFactory.createPolygon(geometryFactory.createLinearRing(new Coordinate[] {
            new Coordinate(0, 0),
            new Coordinate(10, 0),
            new Coordinate(10, 10),
            new Coordinate(0, 10),
            new Coordinate(0, 0)
        }));
        byte[] wkb = new WKBWriter().write(expectedPolygon);
        when(mockResultSet.getBytes(1)).thenReturn(wkb);
        Envelope envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null", envelope);
        assertEquals("Min X should be 0", 0.0, envelope.getMinX(), 0.001);
        assertEquals("Min Y should be 0", 0.0, envelope.getMinY(), 0.001);
        assertEquals("Max X should be 10", 10.0, envelope.getMaxX(), 0.001);
        assertEquals("Max Y should be 10", 10.0, envelope.getMaxY(), 0.001);

        // Test with point (envelope is the point itself)
        Point expectedPoint = geometryFactory.createPoint(new Coordinate(5, 5));
        wkb = new WKBWriter().write(expectedPoint);
        when(mockResultSet.getBytes(1)).thenReturn(wkb);
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Point envelope should not be null", envelope);
        assertEquals("Min X should be 5", 5.0, envelope.getMinX(), 0.001);
        assertEquals("Min Y should be 5", 5.0, envelope.getMinY(), 0.001);
        assertEquals("Max X should be 5", 5.0, envelope.getMaxX(), 0.001);
        assertEquals("Max Y should be 5", 5.0, envelope.getMaxY(), 0.001);

        // Test with null WKB
        when(mockResultSet.getBytes(1)).thenReturn(null);
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null for null WKB", envelope);
        assertTrue("Envelope should be empty for null WKB", envelope.isNull());

        // Test with empty WKB
        when(mockResultSet.getBytes(1)).thenReturn(new byte[0]);
        envelope = dialect.decodeGeometryEnvelope(mockResultSet, 1, mockConnection);

        assertNotNull("Envelope should not be null for empty WKB", envelope);
        assertTrue("Envelope should be empty for empty WKB", envelope.isNull());
    }

    @Test
    public void testConfigurationMethods() {
        // Test default is true (WKB)
        PinotDialectBasic newDialect = new PinotDialectBasic(mockDataStore);
        assertTrue("Default should be WKB mode", newDialect.isUseWKB());

        // Test setting to WKT
        newDialect.setUseWKB(false);
        assertEquals("Should be in WKT mode", false, newDialect.isUseWKB());

        // Test setting to WKB
        newDialect.setUseWKB(true);
        assertEquals("Should be in WKB mode", true, newDialect.isUseWKB());
    }
}
