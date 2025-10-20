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
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import org.apache.pinot.segment.local.utils.GeometrySerializer;
import org.geotools.api.feature.simple.SimpleFeatureType;
import org.geotools.api.feature.type.GeometryDescriptor;
import org.geotools.jdbc.BasicSQLDialect;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.util.factory.Hints;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.io.WKBWriter;

/**
 * SQL dialect for Apache Pinot JDBC support. Pinot supports geometry types stored as WKT (Well-Known Text) or WKB
 * (Well-Known Binary) in VARCHAR columns. This dialect provides encoding/decoding for Point, LineString, Polygon,
 * MultiPoint, MultiLineString, MultiPolygon, and GeometryCollection types supported by Pinot.
 */
public class PinotDialectBasic extends BasicSQLDialect {

    public PinotDialectBasic(JDBCDataStore dataStore) {
        super(dataStore);
    }

    @Override
    public void encodeGeometryEnvelope(String tableName, String geometryColumn, StringBuffer sql) {
        // Pinot doesn't have a native envelope/extent function like PostGIS,
        // so we select the geometry column and compute envelope client-side
        encodeColumnName(null, geometryColumn, sql);
    }

    @Override
    public Envelope decodeGeometryEnvelope(ResultSet rs, int column, Connection cx) throws SQLException {
        Geometry geometry = GeometrySerializer.deserialize(rs.getBytes(column));
        return Objects.isNull(geometry) ? new Envelope() : geometry.getEnvelopeInternal();
    }

    @Override
    public Geometry decodeGeometryValue(
            GeometryDescriptor descriptor,
            ResultSet rs,
            String column,
            GeometryFactory factory,
            Connection cx,
            Hints hints)
            throws IOException, SQLException {
        return GeometrySerializer.deserialize(rs.getBytes(column));
    }

    @Override
    public Geometry decodeGeometryValue(
            GeometryDescriptor descriptor,
            ResultSet rs,
            int column,
            GeometryFactory factory,
            Connection cx,
            Hints hints)
            throws IOException, SQLException {
        return GeometrySerializer.deserialize(rs.getBytes(column));
    }

    @Override
    public void encodeGeometryValue(Geometry value, int dimension, int srid, StringBuffer sql) throws IOException {
        if (value == null) {
            sql.append("NULL");
            return;
        }

        String encoded;
        // Encode as WKB hex string
        WKBWriter writer = new WKBWriter(dimension);
        byte[] wkb = writer.write(value);
        encoded = bytesToHexString(wkb);
        sql.append("ST_GeomFromWKB('").append(encoded).append("')");
    }

    @Override
    public void encodeGeometryColumn(GeometryDescriptor gatt, String prefix, int srid, Hints hints, StringBuffer sql) {
        // For Pinot, we just encode the column name as geometry is stored as VARCHAR
        if (prefix != null) {
            sql.append(prefix).append(".");
        }
        encodeColumnName(null, gatt.getLocalName(), sql);
    }

    public String getName() {
        return "Pinot";
    }

    @Override
    public void registerSqlTypeToClassMappings(java.util.Map<Integer, Class<?>> mappings) {
        super.registerSqlTypeToClassMappings(mappings);
        // Don't override VARCHAR mapping - let getMapping() handle geometry detection
        // based on column name instead of type
    }

    @Override
    public void registerClassToSqlMappings(java.util.Map<Class<?>, Integer> mappings) {
        super.registerClassToSqlMappings(mappings);
        // Map Geometry to VARCHAR for both WKT and WKB since Pinot stores both as strings
        // WKB is stored as hex-encoded strings in Pinot
        mappings.put(Geometry.class, java.sql.Types.VARCHAR);
    }

    @Override
    public Class<?> getMapping(ResultSet columns, Connection cx) throws SQLException {
        String typeName = columns.getString("TYPE_NAME");
        String columnName = columns.getString("COLUMN_NAME");

        // Check if this column is named "geometry" or contains geometry-like data
        if ("geometry".equalsIgnoreCase(columnName)
                || "geom".equalsIgnoreCase(columnName)
                || "the_geom".equalsIgnoreCase(columnName)
                || "shape".equalsIgnoreCase(columnName)) {
            return Geometry.class;
        }

        // Fall back to default mapping
        return super.getMapping(columns, cx);
    }

    @Override
    public Integer getGeometrySRID(String schemaName, String tableName, String columnName, Connection cx)
            throws SQLException {
        // Pinot doesn't have a geometry_columns table like PostGIS
        // Default to WGS84 (4326) which is the most common for geographic data
        // This could be overridden via configuration or table metadata if needed
        return 4326;
    }

    @Override
    public void postCreateTable(String schemaName, SimpleFeatureType featureType, Connection cx) throws SQLException {
        // Pinot doesn't require geometry column registration like PostGIS
        // Geometries are stored as regular VARCHAR columns
        // No spatial indexes need to be created explicitly
    }

    @Override
    public void encodeColumnAlias(String raw, StringBuffer sql) {
        // Pinot doesn't support 'AS' alias syntax in SELECT clause
        // Just skip the alias entirely - column names will be used as-is
        // This means: SELECT column_name instead of SELECT column_name AS "column_name"
    }

    @Override
    public void onSelect(Statement select, Connection cx, org.geotools.api.feature.simple.SimpleFeatureType featureType)
            throws SQLException {
        // Debug logging
        System.out.println("PinotDialectBasic.onSelect called for table: " + featureType.getTypeName());
        System.out.println("  Statement class: " + select.getClass().getName());
        System.out.println("  Connection autocommit: " + cx.getAutoCommit());
        System.out.println("  Connection closed: " + cx.isClosed());

        // Force autocommit for Pinot
        if (!cx.getAutoCommit()) {
            System.out.println("  Setting autocommit to true for Pinot");
            cx.setAutoCommit(true);
            System.out.println("  Connection autocommit after change: " + cx.getAutoCommit());
        }

        // Let's try to verify the query works right here
        try {
            String testQuery = "SELECT COUNT(*) FROM \"" + featureType.getTypeName() + "\"";
            System.out.println("  Testing query: " + testQuery);
            try (Statement testStmt = cx.createStatement();
                    ResultSet rs = testStmt.executeQuery(testQuery)) {
                if (rs.next()) {
                    System.out.println("  Test query result: " + rs.getInt(1) + " rows");
                }
            }
        } catch (Exception e) {
            System.out.println("  Test query failed: " + e.getMessage());
        }

        // Call parent implementation
        super.onSelect(select, cx, featureType);
    }

    @Override
    public boolean isAutoCommitQuery() {
        // Pinot doesn't support traditional transactions - always use autocommit
        return true;
    }

    /**
     * Converts a byte array to hex string for WKB storage.
     *
     * @param bytes byte array
     * @return hex string representation
     */
    private String bytesToHexString(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b & 0xFF));
        }
        return sb.toString();
    }
}
