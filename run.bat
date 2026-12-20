@echo off
setlocal
cd /d "%~dp0"
if exist "AReceiptPlease.jar" (
    java -jar "AReceiptPlease.jar"
) else (
    java -jar "target\AReceiptPlease.jar"
)
if errorlevel 1 pause
