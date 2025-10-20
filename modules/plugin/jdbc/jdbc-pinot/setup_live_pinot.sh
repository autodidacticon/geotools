#!/bin/bash

# Script to setup cities and citieswkb tables in a live Pinot instance
# Controller: localhost:9000
# Broker: localhost:8099

CONTROLLER_URL="http://localhost:9000"

echo "Setting up Pinot tables for live instance..."
echo "Controller URL: $CONTROLLER_URL"
echo "Broker: localhost:8099"

# Function to create schema
create_schema() {
    local schema_file=$1
    local schema_name=$2

    echo "Creating schema: $schema_name"
    curl -X POST "$CONTROLLER_URL/schemas" \
        -H "Content-Type: application/json" \
        -d @"$schema_file"
    echo ""
}

# Function to create table
create_table() {
    local table_config=$1
    local table_name=$2

    echo "Creating table: $table_name"
    curl -X POST "$CONTROLLER_URL/tables" \
        -H "Content-Type: application/json" \
        -d @"$table_config"
    echo ""
}

# Function to ingest CSV data
ingest_csv() {
    local csv_file=$1
    local table_name=$2
    local header=$3

    echo "Ingesting data into $table_name"

    # Create batch config
    local batch_config='{"inputFormat":"csv","recordReader.prop.header":"'$header'","recordReader.prop.delimiter":","}'
    local encoded_batch_config=$(echo -n "$batch_config" | jq -sRr @uri)

    # Use curl with form data for file upload
    curl -X POST "$CONTROLLER_URL/ingestFromFile?tableNameWithType=${table_name}&batchConfigMapStr=$encoded_batch_config" \
        -F "file=@$csv_file"
    echo ""
}

# Navigate to test resources directory
cd src/test/resources

echo "=== Setting up WKT table (cities) ==="

# Create cities schema
create_schema "cities-schema.json" "cities"

# Create cities table
create_table "cities-table-offline.json" "cities"

# Ingest cities data
sleep 2
ingest_csv "cities.csv" "cities_OFFLINE" "city_id,city_name,country,geometry,population,timestampInEpoch"

echo ""
echo "=== Setting up WKB table (citieswkb) ==="

# Create citieswkb schema
create_schema "cities-wkb-schema.json" "citieswkb"

# Create citieswkb table
create_table "cities-wkb-table-offline.json" "citieswkb"

# Ingest citieswkb data
sleep 2
ingest_csv "cities-wkb.csv" "citieswkb_OFFLINE" "city_id,city_name,country,geometry,population,timestampInEpoch"

echo ""
echo "=== Setup Complete ==="
echo "You can now query the following tables:"
echo "  - cities (WKT format)"
echo "  - citieswkb (WKB format)"
echo ""
echo "Example query:"
echo "  curl -X POST 'http://localhost:8099/query/sql' -H 'Content-Type: application/json' -d '{\"sql\":\"SELECT * FROM cities LIMIT 5\"}'"
echo "  curl -X POST 'http://localhost:8099/query/sql' -H 'Content-Type: application/json' -d '{\"sql\":\"SELECT * FROM citieswkb LIMIT 5\"}'"