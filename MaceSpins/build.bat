@echo off
setlocal enableextensions

REM Build and deploy MaceSpins plugin (Windows)
REM - Packages with Maven (skipping tests)
REM - Copies shaded jar to the Paper server plugins folder

set "PROJ=%~dp0"
pushd "%PROJ%"

echo [Build] Packaging with Maven...
mvn -DskipTests package
if errorlevel 1 (
  echo [Build] Maven build failed.
  popd
  exit /b 1
)

set "JAR=%PROJ%target\MaceSpins-1.0-SNAPSHOT-shaded.jar"
set "DEST=C:\Users\Test\Desktop\serverm\plugins\MaceSpins-1.0-SNAPSHOT-shaded.jar"

if not exist "%JAR%" (
  echo [Build] Jar not found: %JAR%
  popd
  exit /b 1
)

echo [Build] Copying jar to "%DEST%"...
copy /Y "%JAR%" "%DEST%" >nul
if errorlevel 1 (
  echo [Build] Copy failed.
  popd
  exit /b 1
)

echo [Build] Done.
popd
exit /b 0
