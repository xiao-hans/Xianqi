"""Build three original audio fixtures locally. Requires Python 3 and FFmpeg."""
import hashlib
import json
import math
from pathlib import Path
import struct
import subprocess
import wave

OUTPUT = Path(__file__).resolve().parents[1] / "build" / "samples"
RATE = 44100
SCORES = {
    "a": (12, (60, 64, 67, 71, 69, 67, 62, 64)),
    "b": (19, (74, 70, 65, 62, 63, 67)),
    "c": (31, (48, 55, 58, 53, 60, 62, 55)),
}


def render(name, seconds, notes):
    raw = OUTPUT / f"{name}.wav"
    mp3 = raw.with_suffix(".mp3")
    with wave.open(str(raw), "wb") as audio:
        audio.setparams((1, 2, RATE, 0, "NONE", ""))
        for beat in range(seconds * 2):
            hz = 440 * 2 ** ((notes[beat % len(notes)] - 69) / 12)
            frames = bytearray()
            for i in range(RATE // 2):
                t = i / RATE
                phase = math.tau * hz * t
                gain = min(1, t * 80, (0.5 - t) * 40) * math.exp(-5 * t)
                sample = gain * (math.sin(phase) + 0.25 * math.sin(2 * phase))
                frames.extend(struct.pack("<h", int(sample * 8500)))
            audio.writeframes(frames)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw), "-map_metadata",
                    "-1", "-codec:a", "libmp3lame", "-b:a", "128k", str(mp3)], check=True)
    decoded = subprocess.check_output(["ffmpeg", "-v", "error", "-xerror", "-i",
                                       str(mp3), "-f", "s16le", "-"])
    if len(decoded) != seconds * RATE * 2 or not any(decoded):
        raise ValueError(f"Invalid decode for {name}")
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in (raw, mp3)}


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    hashes = {}
    for key, score in SCORES.items():
        hashes.update(render(key, *score))
    (OUTPUT / "sha256.json").write_text(json.dumps(hashes, indent=2), encoding="utf-8")
    print("Verified three MP3 files in", OUTPUT)
