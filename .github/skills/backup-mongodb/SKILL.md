---
name: backup-mongodb
description: Create a backup of the Framepost MongoDB database at a user-specified location using mongodump. Use when asked to back up, dump, or export the MongoDB database to a folder.
---

# Back up MongoDB

Input: a destination directory (required). If missing, ask the user where to save the backup.

## Steps

1. Resolve connection settings from environment variables, falling back to the backend defaults:
   - `MONGODB_URI` (default `mongodb://localhost:27017/framepost-phase-1`)
   - `MONGODB_DATABASE` (default `framepost-phase-1`)
   Never print, log, or write the URI if it contains credentials; never commit it.
2. Confirm `mongodump` exists (`command -v mongodump`). If not, tell the user to install MongoDB Database Tools (`brew tap mongodb/brew && brew install mongodb-database-tools`) and stop.
3. Create the destination if needed and a timestamped subfolder, never overwriting an existing backup:

   ```bash
   DEST="<destination>/framepost-backup-$(date +%Y%m%d-%H%M%S)"
   mkdir -p "$DEST"
   mongodump --uri="${MONGODB_URI:-mongodb://localhost:27017}" \
     --db="${MONGODB_DATABASE:-framepost-phase-1}" \
     --gzip --out="$DEST"
   ```

   If the URI already contains the database name, drop `--db`.
4. Verify: exit code is 0 and `$DEST/<database>/` contains `*.bson.gz` files. Report the path and total size (`du -sh "$DEST"`).

## Rules

- Read-only against MongoDB; do not drop, restore, or modify data.
- Do not place backups inside the repository (they may contain user data); warn and ask if the destination is within it.
- Restore is out of scope; mention `mongorestore --gzip --uri=... <DEST>` only if asked.
