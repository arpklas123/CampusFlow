#!/usr/bin/env bash
set -e
cd "$(dirname "$0")"
mkdir -p out
javac -encoding UTF-8 -d out $(find src -name "*.java")
java -cp "out${MYSQL_JDBC_JAR:+:$MYSQL_JDBC_JAR}" campusflow.Main "$@"
