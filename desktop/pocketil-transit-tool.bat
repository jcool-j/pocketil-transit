@echo off
rem PocketIL transit pack tool. Needs Java 17 or newer on this machine.
setlocal
set DIR=%~dp0
java -jar "%DIR%pocketil-transit-tool.jar" %*
if errorlevel 1 pause
