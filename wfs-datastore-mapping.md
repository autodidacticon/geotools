# WFS Request to DataStore API Mapping

When GeoServer receives a WFS request, it translates it to DataStore API calls. Here's how the main WFS operations map:

## Read Operations

**WFS GetFeature → `FeatureSource.getFeatures(Query)`**
- WFS filters become GeoTools `Filter` objects
- PropertyName selections map to `Query.setPropertyNames()`
- MaxFeatures/StartIndex map to `Query.setMaxFeatures()`/`Query.setStartIndex()`
- The DataStore returns a `FeatureCollection` that GeoServer encodes as GML/JSON

**WFS GetFeature (hits) → `FeatureSource.getCount(Query)`**
- ResultType=hits requests only the count without transferring features
- Maps directly to DataStore's count method

## Write Operations (Transactions)

**WFS Transaction Insert → `FeatureStore.addFeatures()`**
- GML/JSON features are parsed into `SimpleFeature` objects
- DataStore's `addFeatures()` method handles the actual insertion

**WFS Transaction Update → `FeatureStore.modifyFeatures()`**
- Property updates map to attribute name/value pairs
- Filter determines which features to update

**WFS Transaction Delete → `FeatureStore.removeFeatures()`**
- WFS filter becomes the deletion criteria

## Schema Operations

**WFS DescribeFeatureType → `DataStore.getSchema()`**
- Returns the `FeatureType` describing the structure
- GeoServer converts this to XSD schema for the response

## Key Classes in the Flow

### 1. GeoServer Side (receives WFS requests)
- WFS service handlers parse requests
- Uses configured DataStores to fetch/modify data

### 2. DataStore API (abstraction layer)
- `DataStore` - Entry point for accessing data
- `FeatureSource`/`FeatureStore` - Read/write interfaces
- `Query` - Encapsulates filters, selections, limits
- `Transaction` - Manages atomic operations

### 3. Implementation (actual data access)
- Each DataStore type (PostGIS, Shapefile, etc.) implements these interfaces
- Translates DataStore API calls to native operations

The beauty of this architecture is that GeoServer doesn't need to know about specific data sources - it just uses the DataStore API, and each DataStore implementation handles the details of accessing its particular data format.