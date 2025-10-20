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

/** Unit tests for PinotDialectBasic WKB (Well-Known Binary) geometry encoding/decoding. */
public class PinotDialectWKBTest {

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
        // WKB is now the default, but set it explicitly for clarity
        dialect.setUseWKB(true);
    }

    @Test
    public void testDecodeGeometryValueInvalidWKB() throws SQLException, FactoryException {
        SimpleFeatureTypeBuilder builder = new SimpleFeatureTypeBuilder();
        builder.setName("test");
        builder.setCRS(CRS.decode("EPSG:4326"));
        builder.add("geom", Point.class);
        SimpleFeatureType featureType = builder.buildFeatureType();
        GeometryDescriptor descriptor = featureType.getGeometryDescriptor();

        // Test invalid WKT
        when(mockResultSet.getBytes("geometry")).thenReturn("INVALID WKT".getBytes());
        try {
            dialect.decodeGeometryValue(
                    descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
            fail("Should have thrown IOException for invalid WKB");
        } catch (IOException e) {
            // Expected exception
        }
    }

    @Test
    public void testEncodeGeometryValueWKB() throws IOException {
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

        // Test empty WKB
        when(mockResultSet.getBytes("geometry")).thenReturn(new byte[0]);
        geom = dialect.decodeGeometryValue(
                descriptor, mockResultSet, "geometry", geometryFactory, mockConnection, new Hints());
        assertNull("Should return null for empty WKB", geom);
    }

    @Test
    public void testDecodeGeometryEnvelopeWKB() throws SQLException, IOException {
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
