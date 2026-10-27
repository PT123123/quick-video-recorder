# Build and publish the custom Quick Video Recorder APK to the local LAN F-Droid repository.
# The recipe advances versionCode from the repository index and keeps the com.fadcam.beta identity.

set windows-shell := ["powershell.exe", "-NoLogo", "-NoProfile", "-Command"]

default:
    @just --list

build:
    .\gradlew.bat assembleDefaultDebug --no-daemon

release:
    powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -File tools/lan-release.ps1

lan-status:
    lanpub status
