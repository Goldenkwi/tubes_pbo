@echo off
rem Compile semua kode lalu bungkus jadi GymFlow.jar (butuh JDK 17 ke atas)
cd /d "%~dp0"
if exist bin rmdir /s /q bin
javac --release 17 -encoding UTF-8 -cp "lib/*" -d bin src/gymflow/*.java src/gymflow/model/*.java src/gymflow/database/*.java src/gymflow/gui/*.java
if errorlevel 1 exit /b 1
jar cfm GymFlow.jar manifest.txt -C bin .
if errorlevel 1 exit /b 1
echo GymFlow.jar berhasil dibuat!
