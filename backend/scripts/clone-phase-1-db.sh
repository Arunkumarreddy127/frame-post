#!/bin/bash
# Clone phase-1 collections from framepost to framepost-phase-1
# Usage: ./backend/scripts/clone-phase-1-db.sh

set -e

DOCKER_CONTAINER="framepost-mongodb-1"
SOURCE_DB="framepost"
TARGET_DB="framepost-phase-1"
COLLECTIONS=(
  "users"
  "user_sessions"
  "pages"
  "content_generations"
  "content_inputs"
  "content_outputs"
  "chat_conversations"
  "chat_messages"
  "instruction_files"
)

echo "=== Phase-1 Database Clone ==="
echo "Source: $SOURCE_DB -> Target: $TARGET_DB"
echo "Collections: ${COLLECTIONS[*]}"
echo

# Check Docker container exists
if ! docker ps --format '{{.Names}}' | grep -q "^${DOCKER_CONTAINER}$"; then
  echo "ERROR: Docker container '$DOCKER_CONTAINER' not found. Start it with: docker compose up -d"
  exit 1
fi

echo "Step 1: Creating target database (if needed)..."
docker exec "$DOCKER_CONTAINER" mongosh "$TARGET_DB" --eval "db.adminCommand('ping')" >/dev/null 2>&1 || true
echo "✓ Target database ready"
echo

echo "Step 2: Cloning collections..."
for collection in "${COLLECTIONS[@]}"; do
  echo "  Cloning $collection..."
  
  # Check if collection exists in source
  count=$(docker exec "$DOCKER_CONTAINER" mongosh "$SOURCE_DB" --eval "db.$collection.countDocuments()" 2>/dev/null | tail -1)
  
  if [ -z "$count" ] || [ "$count" = "0" ]; then
    echo "    → $collection empty or missing (skipping)"
    continue
  fi
  
  # Clone: mongodump of source collection | mongorestore to target
  docker exec "$DOCKER_CONTAINER" mongodump --archive --db "$SOURCE_DB" --collection "$collection" 2>/dev/null \
    | docker exec -i "$DOCKER_CONTAINER" mongorestore --archive --nsFrom="${SOURCE_DB}.${collection}" --nsTo="${TARGET_DB}.${collection}" >/dev/null 2>&1
  
  target_count=$(docker exec "$DOCKER_CONTAINER" mongosh "$TARGET_DB" --eval "db.$collection.countDocuments()" 2>/dev/null | tail -1)
  echo "    ✓ $collection: $target_count documents"
done
echo

echo "Step 3: Initializing productions collection..."
docker exec "$DOCKER_CONTAINER" mongosh "$TARGET_DB" --eval '
  if (!db.getCollectionNames().includes("productions")) {
    db.createCollection("productions");
    db.productions.createIndex({ userId: 1, pageId: 1, updatedAt: -1 }, { name: "production_scope_updated" });
    db.productions.createIndex({ generationIds: 1 }, { name: "production_generation_ids", sparse: true });
    print("✓ productions collection created with indexes");
  } else {
    print("✓ productions collection already exists");
  }
' 2>/dev/null || true
echo

echo "Step 4: Verifying final collections..."
docker exec "$DOCKER_CONTAINER" mongosh "$TARGET_DB" --eval '
  const collections = db.getCollectionNames().sort();
  print("Collections in " + db.getName() + ":");
  collections.forEach(col => {
    const count = db[col].countDocuments();
    print("  " + col + ": " + count);
  });
' 2>/dev/null
echo

echo "=== Clone Complete ==="
echo "Database $TARGET_DB is ready for phase-1."
