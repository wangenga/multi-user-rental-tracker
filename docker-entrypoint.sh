#!/bin/sh
# Starts the rental tracker inside the container.
#
# With SEED_SAMPLE_DATA=true, and only when there is no database on the volume yet,
# the sample database built into the image is copied there first. An existing
# database is never touched, so the flag is safe to leave on.
set -eu

if [ "$SEED_SAMPLE_DATA" = "true" ] && [ ! -e "$DB_PATH" ]; then
    mkdir -p "$(dirname "$DB_PATH")"
    cp /app/seed/multiUser.db "$DB_PATH"
    echo "Loaded the sample data: users liisa, meelis, marili and siim, password password123."
fi

# exec, so the app gets the terminal and Docker's stop signal directly
exec java -cp "/app/app.jar:/app/lib/*" com.rentaltracker.Main "$DB_PATH"
