@echo off
setlocal
cd /d "%~dp0"
if exist "build\install\vsmodelcreator\bin\vsmodelcreator.bat" (
    call "build\install\vsmodelcreator\bin\vsmodelcreator.bat" %*
) else (
    call gradlew.bat run --args="%*"
)
endlocal
