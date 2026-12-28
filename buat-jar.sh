#!/bin/sh
# Compile semua kode lalu bungkus jadi GymFlow.jar (butuh JDK 17 ke atas)
cd "$(dirname "$0")" || exit 1
rm -rf bin
javac --release 17 -encoding UTF-8 -cp "lib/*" -d bin $(find src -name '*.java') || exit 1
jar cfm GymFlow.jar manifest.txt -C bin . || exit 1
echo "GymFlow.jar berhasil dibuat!"
