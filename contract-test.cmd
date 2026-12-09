@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0contract-test.ps1" %*
