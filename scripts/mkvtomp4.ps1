
param (
    [string]$InputFolder
)

# Check if input folder exists
if (-not (Test-Path $InputFolder)) {
    Write-Host "❌ Input folder not found: $InputFolder"
    exit 1
}

# Get all MKV files in the folder
$mkvFiles = Get-ChildItem -Path $InputFolder -Filter *.mkv -File -Recurse

if ($mkvFiles.Count -eq 0) {
    Write-Host "⚠️ No MKV files found in $InputFolder."
    exit 0
}

foreach ($file in $mkvFiles) {
    $InputFile = $file.FullName
    $OutputFile = [System.IO.Path]::ChangeExtension($InputFile, ".mp4")

    # Get stream info from ffprobe
    $ffprobe = & ffprobe -v quiet -print_format json -show_streams -i $InputFile | ConvertFrom-Json

    # Collect subtitle stream mappings
    $mapArgs = @()
    $metadataArgs = @()
    $subIndex = 0

    foreach ($stream in $ffprobe.streams) {
        if ($stream.codec_type -eq "subtitle") {
            $lang = if ($stream.tags.language) { $stream.tags.language } else { "und" }
            $mapArgs += "-map 0:s:$($stream.index)"
            $metadataArgs += "-metadata:s:s:$subIndex language=$lang"
            $subIndex++
            Write-Host "🔍 Found subtitle stream: Index=$($stream.index), Language=$lang"
        }
    }

    # If no subtitles found
    if ($subIndex -eq 0) {
        Write-Host "⚠️ No subtitles found in $InputFile. Creating MP4 without subs..."
        & ffmpeg -i $InputFile -map 0 -c:v copy -c:a copy $OutputFile
        continue
    }

    # Build ffmpeg command
    $cmd = @(
        "ffmpeg", "-i", "`"$InputFile`"", 
        "-map 0", 
        "-c:v copy", 
        "-c:a copy", 
        "-c:s mov_text"
    ) + $metadataArgs + "`"$OutputFile`""

    # Run ffmpeg
    Write-Host "▶️ Running:" ($cmd -join " ")
    Invoke-Expression ($cmd -join " ")
}

Write-Host "✅ Conversion finished: $OutputFile"