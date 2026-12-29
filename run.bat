@echo off
setlocal
cd /d "%~dp0"
if exist "build\install\vsmodelcreator\bin\vsmodelcreator.bat" (
    call "build\install\vsmodelcreator\bin\vsmodelcreator.bat" %*
) else (
    if "%~1"=="" (
        call gradlew.bat run
    ) else (
        call gradlew.bat run --args="%*"
    )
)
endlocal
