<!-- 
FORMAT GUIDELINES:
- Use # for section headers (# New Features, # Fixes)
- Use bullet points with - for individual changes
- Comments like this won't be displayed in the app
-->

# Patch Note
- This version is a patch update to v3.0.0, addressing critical bug regarding MIC and F-Droid compatibility.

# ⚠️ Breaking Change ⚠️
- FadCam now uses fragmented MP4 format for video files. It is better to backup your existing videos before updating, just in case.

---

# ✨ New Features  

- **FadMic**: Microphone-only recording to `.m4a` with a foreground service, pause/resume, level meter, and its own library with playback, rename and delete.
- **FadRec**: New screen recorder with annotation tools (pen, eraser, text, shapes) and layer management.
- **FadCam Remote**: Stream your camera live over local network with remote control and real-time monitoring.
- **Custom Watermark**: Add personalized text to your videos (license plate, location, etc.).
- **In-App What's New**: New feature highlights after updates, no external links needed.

# 🐞 Bug Fixes & Improvements
- Fixed video corruption—videos now playable even if app crashes.
- Standalone Beta Installation with isolated storage.
- 45-50% CPU reduction, 28-33% better battery life during recording.
- Smart debug logging—pauses during recording, active for troubleshooting.
- Improved UI and reordered settings for faster access.  
- **Quick tools UI**: the photo, trim, schedule, camera-option, live-stream and hardware-shortcut screens now share the app's card layout and follow the selected colour theme; their labels moved into string resources instead of bilingual text hardcoded in Java.


