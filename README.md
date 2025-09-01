# CastPlayer

CastPlayer is an Android app for streaming MKV and MP4 videos from your device to a Google Chromecast, with support for embedded and external subtitles.

## Features
- Select MKV/MP4 files from local storage
- Extract embedded subtitles (SRT, 3GPP-TT)
- Discover and select external subtitles (SRT) from the movie folder or a subfolder
- Convert subtitles to VTT for Chromecast compatibility
- Serve video and subtitle files via an embedded NanoHTTPD server
- Cast to Chromecast using the Google Cast SDK
- Runs HTTP server as a foreground service with WakeLock for reliable streaming

## How It Works
1. **File Selection**: Pick a video file using the built-in file picker.
2. **Subtitle Extraction**: Embedded subtitles are listed; external subtitles are discovered in the same folder or a subfolder named after the movie.
3. **Streaming**: The app starts a local HTTP server (NanoHTTPD) as a foreground service to serve video and subtitle files.
4. **Casting**: Send the video and selected subtitle to Chromecast. Subtitles are converted to VTT if needed.
5. **Reliability**: The HTTP server runs as a foreground service with WakeLock to prevent interruptions during casting.

## Usage
- Open the app and select a video file.
- Choose a subtitle track (embedded or external).
- Start streaming and cast to your Chromecast device.

## Requirements
- Android 6.0 (API 23) or newer
- Chromecast device or Cast-enabled display

## Project Structure
- `MainActivity.kt`: Main UI and workflow
- `SubtitleExtractor.kt`: Subtitle extraction and conversion
- `LocalHttpServer.kt`: Embedded HTTP server
- `LocalHttpServerService.kt`: Foreground service for HTTP server with WakeLock

## Permissions
- Storage access (for video/subtitle files)
- Internet (for HTTP server and casting)

## Notes
- External subtitles: Place `.srt` files in the same folder as the movie or in a subfolder named after the movie (e.g., `mymovie/mysub.srt` for `mymovie.mkv`).
- The app keeps the HTTP server running as long as casting is active.

## License
MIT
