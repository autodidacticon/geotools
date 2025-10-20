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
import org.geotools.api.feature.type.GeometryDescriptor;
import org.geotools.jdbc.BasicSQLDialect;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.util.factory.Hints;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKBReader;
import org.locationtech.jts.io.WKBWriter;
import org.locationtech.jts.io.WKTReader;
import org.locationtech.jts.io.WKTWriter;

/**
 * Minimal SQL dialect for Apache Pinot JDBC support. Pinot offers ANSI-like SQL over JDBC, but currently does not
 * provide native geometry types; this basic dialect treats everything as standard SQL and relies on application-level
 * mapping of attributes. Supports both WKT (Well-Known Text) and WKB (Well-Known Binary) geometry storage formats.
 */
public class PinotDialectBasic extends BasicSQLDialect {

    /** Flag indicating whether geometries are stored as WKB (true) or WKT (false) */
    private boolean useWKB = true;

    public PinotDialectBasic(JDBCDataStore dataStore) {
        super(dataStore);
    }

    @Override
    public void encodeGeometryEnvelope(String tableName, String geometryColumn, StringBuffer sql) {
        // Pinot stores geometry as WKT strings or WKB bytes, so we can directly select the column
        encodeColumnName(null, geometryColumn, sql);
    }

    @Override
    public Envelope decodeGeometryEnvelope(ResultSet rs, int column, Connection cx) throws SQLException, IOException {
        Geometry g;

        if (useWKB) {
            // Handle as WKB - Pinot stores WKB as hex strings, not raw bytes
            byte[] wkbHex = rs.getBytes(column);
            if (wkbHex.length == 0) {
                return new Envelope();
            }
            try {
                g = new WKBReader().read(wkbHex);
            } catch (ParseException e) {
                throw new IOException("Error decoding envelope WKB", e);
            } catch (Exception e) {
                throw new IOException("Error converting hex string to WKB bytes", e);
            }
        } else {
            // Handle as WKT
            String wkt = rs.getString(column);
            if (wkt == null) {
                return new Envelope();
            }
            wkt = wkt.trim();
            if (wkt.isEmpty()) {
                return new Envelope();
            }
            try {
                g = new WKTReader().read(wkt);
            } catch (ParseException e) {
                throw new IOException("Error decoding envelope WKT", e);
            }
        }
        return g == null ? new Envelope() : g.getEnvelopeInternal();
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

        if (useWKB) {
            // Handle as WKB - Pinot stores WKB as hex strings, not raw bytes
            byte[] wkbHex = rs.getBytes(column);
            if (wkbHex.length == 0) {
                return null;
            }
            try {
                return new WKBReader(factory).read(wkbHex);
            } catch (ParseException e) {
                throw new IOException("Error decoding WKB", e);
            } catch (Exception e) {
                throw new IOException("Error converting hex string to WKB bytes", e);
            }
        } else {
            // Handle as WKT
            String wkt = rs.getString(column);
            if (Objects.isNull(wkt)) {
                return null;
            }
            wkt = wkt.trim();
            if (wkt.isEmpty()) {
                return null;
            }
            try {
                return new WKTReader(factory).read(wkt);
            } catch (ParseException e) {
                throw new IOException("Error decoding WKT", e);
            }
        }
    }

    @Override
    public void encodeGeometryValue(Geometry value, int dimension, int srid, StringBuffer sql) throws IOException {
        if (value == null || value.isEmpty()) {
            sql.append("NULL");
            return;
        }

        if (useWKB) {
            // Encode as WKB
            sql.append("ST_GeomFromWKB(");
            byte[] wkb = new WKBWriter().write(value);
            sql.append("0x");
            for (byte b : wkb) {
                sql.append(String.format("%02x", b));
            }
            sql.append(", ").append(srid).append(")");
        } else {
            // Encode as WKT
            sql.append("ST_GeomFromText('");
            sql.append(new WKTWriter().write(value));
            sql.append("', ").append(srid).append(")");
        }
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
        // Default to WGS84 (4326) for now
        // In a real implementation, this might be stored in metadata or configuration
        return 4326;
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
     * Sets the geometry storage format for this dialect.
     *
     * @param useWKB true to use WKB format, false to use WKT format
     */
    public void setUseWKB(boolean useWKB) {
        this.useWKB = useWKB;
    }

    /**
     * Gets the current geometry storage format.
     *
     * @return true if using WKB, false if using WKT
     */
    public boolean isUseWKB() {
        return useWKB;
    }

    /**
     * Converts a hex string to byte array for WKB processing.
     *
     * @param hexString hex string representation of WKB
     * @return byte array
     */
    private byte[] hexStringToBytes(String hexString) {
        if (hexString == null || hexString.length() % 2 != 0) {
            throw new IllegalArgumentException("Invalid hex string");
        }

        byte[] bytes = new byte[hexString.length() / 2];
        for (int i = 0; i < hexString.length(); i += 2) {
            bytes[i / 2] = (byte) Integer.parseInt(hexString.substring(i, i + 2), 16);
        }
        return bytes;
    }
}
