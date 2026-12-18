@echo off
setlocal
cd /d "%~dp0"

REM ---- change this when you want a new version number (numbers only) ----
set VERSION=1.0.1
set FX=27.0.1.1

where javac >nul 2>nul || (echo javac not found. Install JDK 25 and set JAVA_HOME. & goto :fail)
where jpackage >nul 2>nul || (echo jpackage not found. Install JDK 25 and set JAVA_HOME. & goto :fail)
javac -version

echo [1/5] Getting JavaFX %FX% jars...
if exist target rmdir /s /q target
mkdir target\libs target\classes target\jpkg
if exist "%USERPROFILE%\.m2\repository\org\openjfx" (
  for /r "%USERPROFILE%\.m2\repository\org\openjfx" %%f in (*%FX%-win.jar) do copy /y "%%f" target\libs\ >nul
)
if not exist target\libs\javafx-media-%FX%-win.jar (
  echo Not found locally, downloading from Maven Central...
  for %%m in (base graphics controls media) do (
    powershell -NoProfile -Command "Invoke-WebRequest -UseBasicParsing 'https://repo1.maven.org/maven2/org/openjfx/javafx-%%m/%FX%/javafx-%%m-%FX%-win.jar' -OutFile 'target\libs\javafx-%%m-%FX%-win.jar'" || goto :fail
  )
)
dir /b target\libs

echo [2/5] Compiling src...
javac --release 25 -encoding UTF-8 --module-path target\libs --add-modules javafx.controls,javafx.media -d target\classes src\*.java || goto :fail

echo [3/5] Making flitt.jar...
jar --create --file target\jpkg\flitt.jar --main-class App -C target\classes . || goto :fail

echo [4/5] Rebuilding dist\Flitt (Flitt.exe)...
if exist dist\Flitt rmdir /s /q dist\Flitt
jpackage --type app-image --name Flitt --dest dist ^
  --input target\jpkg --main-jar flitt.jar --main-class App ^
  --module-path target\libs ^
  --add-modules java.base,java.datatransfer,java.xml,java.prefs,java.desktop,javafx.base,javafx.graphics,javafx.controls,javafx.media ^
  --java-options "--enable-native-access=javafx.graphics" ^
  --icon FLITT.ss.ico --app-version %VERSION% || goto :fail
copy /y FLITT.ss.png dist\Flitt\ >nul

echo [5/5] Zipping release...
powershell -NoProfile -Command "Compress-Archive -Path 'dist\Flitt' -DestinationPath 'dist\FLITT-v%VERSION%-windows.zip' -Force" || goto :fail

echo.
echo Done. Run dist\Flitt\Flitt.exe
echo Release zip: dist\FLITT-v%VERSION%-windows.zip
pause
exit /b 0

:fail
echo.
echo Build failed. Scroll up for the error.
pause
exit /b 1
