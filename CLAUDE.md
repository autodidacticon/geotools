# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

GeoTools is an open source Java library for geospatial data processing. It provides tools for working with geographic information systems (GIS), supports numerous spatial data formats and standards, and is built using Maven.

## Build Commands

### Basic Build
```bash
# Clean build with tests
mvn clean install

# Build without tests
mvn clean install -DskipTests

# Build specific module (from module directory)
mvn clean install
```

### Testing
```bash
# Run all tests
mvn test

# Run specific test class
mvn test -Dtest=ClassName

# Run specific test method
mvn test -Dtest=ClassName#methodName

# Run online tests (requires network)
mvn test -P online

# Run stress tests
mvn test -P stress

# Run extensive tests
mvn test -P extensive.tests
```

### Code Quality
```bash
# Apply code formatting with Spotless
mvn spotless:apply

# Check code formatting
mvn spotless:check

# Run checkstyle (enable with -Dqa property)
mvn clean install -Dqa

# Sort POM files
mvn sortpom:sort
```

## Architecture

### Module Structure

The codebase is organized into hierarchical modules:

- **modules/library/** - Core GeoTools libraries
  - `api` - Core interfaces and abstract classes
  - `main` - Main implementation classes
  - `metadata` - Metadata handling
  - `coverage` - Raster data support
  - `jdbc` - JDBC database connectivity base

- **modules/plugin/** - Format and datastore plugins
  - `jdbc/*` - Database-specific JDBC implementations (postgis, oracle, mysql, etc.)
  - `geopkg` - GeoPackage support
  - `geotiff` - GeoTIFF format support
  - `shapefile` - Shapefile format support

- **modules/extension/** - Optional extensions
  - Additional functionality built on top of core libraries

- **modules/ogc/** - OGC specification implementations
  - Web service models and standards support

- **modules/unsupported/** - Experimental or community modules
  - Code not yet ready for production use

### Key Design Patterns

1. **Factory Pattern**: DataStore creation uses DataStoreFactory implementations
2. **SPI (Service Provider Interface)**: Plugin discovery via Java SPI mechanism
3. **Filter/Expression Pattern**: OGC filter implementation for querying features
4. **Visitor Pattern**: Used extensively in filter and expression evaluation

### JDBC DataStore Architecture

JDBC-based datastores follow a common pattern:
- Base classes in `modules/library/jdbc`
- Database-specific implementations in `modules/plugin/jdbc/*`
- Each JDBC plugin provides:
  - DataStoreFactory for connection management
  - SQLDialect for database-specific SQL generation
  - Test infrastructure with OnlineTest pattern for integration tests

## Development Patterns

### Testing Conventions

- Unit tests: `*Test.java` - run by default
- Integration tests: `*OnlineTest.java` - require `-P online` profile
- Stress tests: `*StressTest.java` - require `-P stress` profile
- Tests requiring network/database use system properties for configuration

### Adding New JDBC DataStore

When implementing a new JDBC datastore:
1. Create module in `modules/plugin/jdbc/jdbc-<database>`
2. Extend `JDBCDataStoreFactory` and `BasicSQLDialect`
3. Register factory via SPI in `META-INF/services`
4. Implement OnlineTest suite for integration testing
5. Follow existing patterns from postgis/mysql implementations

## Important Notes

- Java 11+ required for building
- Maven 3.6+ required
- Tests may require specific database instances for OnlineTest classes
- Use existing module patterns when adding new functionality
- Follow OGC standards for spatial operations and data handling

## WFS Query Examples

For a point at coordinates [-89.9748, 35.9318]:

### Option 1: Using BBOX (simpler)
```
http://localhost:8080/geoserver/nasa/ows?service=WFS&version=1.0.0&request=GetFeature&typeName=nasa:entity&maxFeatures=50&outputFormat=application/json&CQL_FILTER=BBOX(geometry,-90.5,35.5,-89.5,36.5)
```

### Option 2: Using INTERSECTS with POLYGON
```
http://localhost:8080/geoserver/nasa/ows?service=WFS&version=1.0.0&request=GetFeature&typeName=nasa:entity&maxFeatures=50&outputFormat=application/json&CQL_FILTER=INTERSECTS(geometry,POLYGON((-90.5 35.5,-90.5 36.5,-89.5 36.5,-89.5 35.5,-90.5 35.5)))
```

### Option 3: Using DWITHIN for proximity search
```
http://localhost:8080/geoserver/nasa/ows?service=WFS&version=1.0.0&request=GetFeature&typeName=nasa:entity&maxFeatures=50&outputFormat=application/json&CQL_FILTER=DWITHIN(geometry,POINT(-89.9748 35.9318),1,kilometers)
```