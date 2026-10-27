<!-- 
    CHANGELOG FORMAT GUIDE
    =====================
    
    Markdown Syntax:
    - Use # for main headers (h1)
    - Use ## for section headers (h2)  
    - Use ### for subsection headers (h3)
    - Use --- on its own line for visual dividers
    - Use - for bullet points
    - Emojis are supported throughout
    
    Example:
    # Main Title (h1 - largest, uses 28sp)
    ## Section Title (h2 - 22sp)
    ### Subsection (h3 - 18sp)
    
    - Bullet point content
    - Another point
    
    --- (becomes visual divider)
    
    # Next Major Section

    # You can use images too, paste them in assets/changelog/ and reference like this:
    ![demo.png](demo.png)
    
    NOTE: This file is parsed to render dividers, headers, and content dynamically.
-->

# Note
`Many users are unaware of a hidden feature in FadCam. Yes, there is a trash directory, but it is normally inaccessible for the user’s privacy. To access it, simply long-press the FadCam icon you see in the header of the Home tab, and you will enter it. From there, you can recover deleted files or permanently delete them. Hopefully, this will reduce emails about “Where is my deleted video?” :)`

# Patch Note
`This version is a patch update to v3.0.0, addressing critical bug regarding MIC and F-Droid compatibility.`

---

# ✨ New Features  

## This What's New Page
- As a user, I dislike external links for every little thing in the app, so here is the new in-app **What's New** page to showcase new features after updates.

## 🧰 Quick Tools - Redesigned
- Photo, trim, schedule, camera-option, live-stream and hardware-shortcut screens now use the same card layout as the rest of the app.
- They follow the colour theme you picked in settings instead of a fixed default.
- Labels are proper app strings, so the interface is one language at a time rather than mixed text.

## 🎙️ FadMic - Microphone Recording
- Switch to the **FadMic** mode on the home header to record audio only. Files are saved as `.m4a` in `Music/QuickVideoRecorder`.
- Pick bitrate, audio source and mono/stereo; pause and resume mid-recording, or discard it.
- Recording keeps running with a visible notification when you leave the app or lock the screen, with pause/save/discard actions.
- The list below the recorder plays back, renames and deletes your recordings.

## 📸 FadRec - Screen Recorder & Annotation
- Record your screen using the **FadRec** tab. Videos are saved in the `Records` tab with the `FadRec_` prefix.
- **Screen annotation tools** including pen, eraser, text, and shapes
- **Layer and page management** for complex multi-page designs
- **Version control system** with undo/redo and soft delete architecture
- **Automatic project saving** with full recovery options
- **Sidebar overlay menu** for quick-access recording controls from any app

## 🏠 FadCam Remote - Live Streaming & Remote Control
![fadcam_remote_demo.png](fadcam_remote_demo.png)

- Stream your camera feed live over your local network with a beautiful web interface.
- Remote control features: start/stop recording, change settings, toggle torch, trigger security alarms.
- Real-time monitoring: battery level, storage status, recording status, and memory/storage usage.

## 🏠 Home
- Improved UI for better user experience.

## ⚙️ Settings & UI
- Reordered settings for faster access to commonly used options.
- `New` feature badges appear when you update the app to highlight new features.

## 📷 Camera
- Migrated to **fragmented MP4** format for zero risk of file corruption.
- **Custom watermark text**: Add personalized text to your videos (e.g., license plate, location name, room identifier).

---

# 🛠️ Improvements

## 🐞 Bug Fixes 
- Fixed video corruption issues - videos now remain playable even if the app crashes or phone shuts down unexpectedly.
- Patched a memory leak issue.
- **Standalone Beta Installation** — FadCam Beta now installs alongside the main app with fully isolated storage without needing to uninstall the main app.
- Various minor bug fixes and improvements.

## ⚡ Performance Optimization
- We've significantly optimized FadCam to use less CPU and battery during recording. Debug logging is now smart - it automatically pauses when you're recording, and error logs stay active for troubleshooting. Storage updates, clock rendering, and memory allocations have all been fine-tuned for better overall performance.
- Refactored wake lock management to be handled within the RecordingService instead of HomeFragment.

| Metric | Before | After | Improvement |
|--------|--------|-------|-------------|
| **CPU Usage** | 25-35% | 13-18% | **↓ 45-50%** |
| **Battery Life** | ~12 hours | ~15-16 hours | **↑ 28-33%** |
| **Memory Usage** | 400-500 MB | 280-320 MB | **↓ 30%** |
| **Debug I/O** | High | Minimal | **↓ 90%** |

---

Thank you for using FadCam :)