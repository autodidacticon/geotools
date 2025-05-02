package org.geotools.data.trino;

import org.geotools.jdbc.BasicSQLDialect;
import org.geotools.jdbc.JDBCDataStore;
import org.geotools.util.factory.Hints;
import org.locationtech.jts.geom.Envelope;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.io.WKBReader;
import org.locationtech.jts.io.WKBWriter;
import io.trino.client.ClientStandardTypes;

import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Map;

public class TrinoDialect extends BasicSQLDialect {
    private static final WKBReader WKB_READER = new WKBReader();
    private static final WKBWriter WKB_WRITER = new WKBWriter();

    public TrinoDialect(JDBCDataStore dataStore) {
        super(dataStore);
    }

    @Override
    public void registerSqlTypeNameToClassMappings(Map<String, Class<?>> mappings) {
        super.registerSqlTypeNameToClassMappings(mappings);
        
        // Standard SQL types from ClientStandardTypes
        mappings.put(ClientStandardTypes.BOOLEAN, Boolean.class);
        mappings.put(ClientStandardTypes.TINYINT, Byte.class);
        mappings.put(ClientStandardTypes.SMALLINT, Short.class);
        mappings.put(ClientStandardTypes.INTEGER, Integer.class);
        mappings.put(ClientStandardTypes.BIGINT, Long.class);
        mappings.put(ClientStandardTypes.REAL, Float.class);
        mappings.put(ClientStandardTypes.DOUBLE, Double.class);
        mappings.put(ClientStandardTypes.DECIMAL, java.math.BigDecimal.class);
        mappings.put(ClientStandardTypes.VARCHAR, String.class);
        mappings.put(ClientStandardTypes.CHAR, String.class);
        mappings.put(ClientStandardTypes.VARBINARY, byte[].class);
        mappings.put(ClientStandardTypes.DATE, java.sql.Date.class);
        mappings.put(ClientStandardTypes.TIME, java.sql.Time.class);
        mappings.put(ClientStandardTypes.TIMESTAMP, java.sql.Timestamp.class);
        
        // Geometry types
        mappings.put(ClientStandardTypes.GEOMETRY, Geometry.class);
    }

    @Override
    public void registerSqlTypeToSqlTypeNameOverrides(Map<Integer, String> overrides) {
        // Standard type mappings from ClientStandardTypes
        overrides.put(Types.BOOLEAN, ClientStandardTypes.BOOLEAN);
        overrides.put(Types.TINYINT, ClientStandardTypes.TINYINT);
        overrides.put(Types.SMALLINT, ClientStandardTypes.SMALLINT);
        overrides.put(Types.INTEGER, ClientStandardTypes.INTEGER);
        overrides.put(Types.BIGINT, ClientStandardTypes.BIGINT);
        overrides.put(Types.FLOAT, ClientStandardTypes.REAL);
        overrides.put(Types.DOUBLE, ClientStandardTypes.DOUBLE);
        overrides.put(Types.DECIMAL, ClientStandardTypes.DECIMAL);
        overrides.put(Types.VARCHAR, ClientStandardTypes.VARCHAR);
        overrides.put(Types.CHAR, ClientStandardTypes.CHAR);
        overrides.put(Types.BINARY, ClientStandardTypes.VARBINARY);
        overrides.put(Types.DATE, ClientStandardTypes.DATE);
        overrides.put(Types.TIME, ClientStandardTypes.TIME);
        overrides.put(Types.TIMESTAMP, ClientStandardTypes.TIMESTAMP);
    }

    @Override
    public Integer getGeometrySRID(String schemaName, String tableName, String columnName,
            Connection cx) throws SQLException {
        // For now, assume SRID 4326 (WGS84) as default
        return 4326;
    }

    @Override
    public Geometry decodeGeometryValue(GeometryFactory factory, ResultSet rs, int column,
            Hints hints) throws IOException, SQLException {
        byte[] bytes = rs.getBytes(column);
        if (bytes == null) {
            return null;
        }
        try {
            return WKB_READER.read(bytes);
        } catch (Exception e) {
            throw new IOException("Error decoding WKB geometry", e);
        }
    }

    @Override
    public void encodeGeometryValue(Geometry value, int dimension, int srid, StringBuffer sql)
            throws IOException {
        if (value == null) {
            sql.append("NULL");
            return;
        }
        sql.append("ST_GeomFromWKB(");
        byte[] bytes = WKB_WRITER.write(value);
        sql.append("X'").append(toHexString(bytes)).append("'");
        sql.append(", ").append(srid);
        sql.append(")");
    }

    private String toHexString(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    @Override
    public boolean includeTable(String schemaName, String tableName, Connection cx)
            throws SQLException {
        return true;
    }

    @Override
    public String getGeometryTypeName(Integer type) {
        return ClientStandardTypes.GEOMETRY;
    }

    @Override
    public void encodePrimaryKey(String column, StringBuffer sql) {
        encodeColumnName(null, column, sql);
    }

    @Override
    public String getSequenceForColumn(String schemaName, String tableName,
            String columnName, Connection cx) throws SQLException {
        return null;
    }

    @Override
    public Object getNextSequenceValue(String schemaName, String sequenceName,
            Connection cx) throws SQLException {
        return null;
    }

    @Override
    public boolean isLimitOffsetSupported() {
        return true;
    }

    @Override
    public void applyLimitOffset(StringBuffer sql, int limit, int offset) {
        if (limit >= 0 && offset > 0) {
            sql.append(" OFFSET ").append(offset).append(" LIMIT ").append(limit);
        } else if (limit >= 0) {
            sql.append(" LIMIT ").append(limit);
        } else if (offset > 0) {
            sql.append(" OFFSET ").append(offset);
        }
    }

    @Override
    public void encodeTableAlias(String raw, StringBuffer sql) {
        sql.append(" ").append(raw).append(" ");
    }

    @Override
    public void encodeColumnName(String prefix, String raw, StringBuffer sql) {
        if (prefix != null) {
            sql.append(prefix).append(".");
        }
        sql.append('"').append(raw).append('"');
    }

    @Override
    public void encodeTableName(String raw, StringBuffer sql) {
        sql.append('"').append(raw).append('"');
    }

    @Override
    public void encodeGeometryEnvelope(String tableName, String geometryColumn, StringBuffer sql) {
        sql.append("ST_Envelope(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(")");
    }

    @Override
    public Envelope decodeGeometryEnvelope(ResultSet rs, int column, Connection cx) throws SQLException, IOException {
        Geometry g = decodeGeometryValue(null, rs, column, null);
        return g != null ? g.getEnvelopeInternal() : null;
    }

    @Override
    public void encodeGeometryColumn(GeometryDescriptor gatt, String prefix, int srid, Hints hints, StringBuffer sql) {
        encodeColumnName(prefix, gatt.getLocalName(), sql);
    }

    public void encodeBBOX(String geometryColumn, Envelope bbox, StringBuffer sql) {
        sql.append("ST_Intersects(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ST_GeomFromBinary(");
        sql.append("X'");
        sql.append(WKB_WRITER.write(bbox));
        sql.append("'");
        sql.append("))");
    }

    @Override
    public void encodeIntersects(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Intersects(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeContains(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Contains(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeWithin(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Within(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeEquals(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Equals(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeDisjoint(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Disjoint(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeOverlaps(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Overlaps(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeCrosses(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Crosses(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public void encodeTouches(String geometryColumn, Geometry geometry, StringBuffer sql) throws IOException {
        sql.append("ST_Touches(");
        encodeColumnName(null, geometryColumn, sql);
        sql.append(", ");
        encodeGeometryValue(geometry, -1, sql);
        sql.append(")");
    }

    @Override
    public boolean isGroupBySupported() {
        return true;
    }

    @Override
    public boolean isAggregatedSortSupported(String function) {
        return true;
    }
} 