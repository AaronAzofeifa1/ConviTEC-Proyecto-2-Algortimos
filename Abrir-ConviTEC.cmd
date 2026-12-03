@echo off
setlocal
cd /d "%~dp0"
set "CONVITEC_ESPACIO=convitec.web.local"
set "CONVITEC_DATOS=%~dp0data"
java -cp "target/classes;lib/*" convitec.web.Inicio
if errorlevel 1 pause
