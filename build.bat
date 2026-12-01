@echo off
setlocal
cd /d "%~dp0"
echo === ufplus: building ===
call gradlew.bat build --console=plain
if errorlevel 1 (
  echo.
  echo BUILD FAILED
  pause
  exit /b 1
)
echo.
echo === Done. Jar: build\libs ===
explorer build\libs
pause
