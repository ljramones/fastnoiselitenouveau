#!/bin/bash
# Run the FastNoiseLite Nouveau Samples Launcher
# Requires JDK 25

set -e
cd "$(dirname "$0")"

if [[ -z "${JAVA_HOME:-}" && -x /usr/libexec/java_home ]]; then
    JAVA_HOME=$(/usr/libexec/java_home -v 25)
    export JAVA_HOME
fi

# Install the parent POM and core JAR before Maven launches the application module.
mvn -pl noisegen-lib -am install -DskipTests -q "$@"
exec mvn -pl samples javafx:run "$@"
