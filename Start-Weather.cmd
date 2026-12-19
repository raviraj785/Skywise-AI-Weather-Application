@echo off
setlocal
pushd "%~dp0"
where java >nul 2>&1
if errorlevel 1 (
  echo Install a JDK 21 or newer and add its bin folder to PATH.
  pause
  exit /b 1
)
set "APP_JAR=dist\weather-ai.jar"
if exist "target\weather-ai-1.0.0.jar" set "APP_JAR=target\weather-ai-1.0.0.jar"
if not exist "%APP_JAR%" (
  echo Build the project first with mvnw.cmd clean package
  pause
  exit /b 1
)
if not defined PORT set "PORT=8080"
echo After 'Started WeatherAiApplication' appears, open http://127.0.0.1:%PORT%/
echo Stop the app here with Ctrl+C before starting a second copy in Eclipse.
java -jar "%APP_JAR%"
popd
pause
