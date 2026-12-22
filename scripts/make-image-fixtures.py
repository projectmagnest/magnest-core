#!/usr/bin/env python3
"""Makes the small test images used by the storage tests (CORE-IMG-3, 4, 5, 8, 9).

The images are committed; run this only to change or add one:
    python3 scripts/make-image-fixtures.py
Needs Pillow (with WebP and AVIF support) and the `vips` command line (brew install vips).
Output: modules/storage/storage-impl/src/componentTest/resources/images/.
"""

import io
import struct
import subprocess
import zlib
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parent.parent / "modules/storage/storage-impl/src/componentTest/resources/images"


def picture(width, height, colour=(200, 80, 40)):
    """A picture with some detail, so that compression has something to do."""
    image = Image.new("RGB", (width, height), colour)
    draw = ImageDraw.Draw(image)
    for i in range(0, max(width, height), 7):
        draw.line([(i, 0), (0, i)], fill=((i * 3) % 255, (i * 7) % 255, (i * 11) % 255), width=2)
    return image


def frames(count, width=48, height=32):
    return [picture(width, height, ((60 * i) % 255, 120, 200)) for i in range(count)]


def write(name, data):
    (OUT / name).write_bytes(data)
    print(f"{name}: {len(data)} bytes")


def save(image, fmt, **options):
    buffer = io.BytesIO()
    image.save(buffer, fmt, **options)
    return buffer.getvalue()


def main():
    OUT.mkdir(parents=True, exist_ok=True)

    # A photo taken with the camera turned: stored 60x40, shown 40x60 (EXIF orientation 6), with a place.
    exif = Image.Exif()
    exif[0x0112] = 6  # Orientation: rotate 90° clockwise to show
    exif.get_ifd(0x8769)[0x9003] = "2026:11:03 10:20:30"  # DateTimeOriginal, in the Exif IFD as cameras write it
    gps = {1: "N", 2: (52.0, 31.0, 12.0), 3: "E", 4: (13.0, 24.0, 18.0)}
    exif[0x8825] = gps
    write("rotated-with-place.jpg", save(picture(60, 40), "JPEG", quality=95, exif=exif.tobytes()))

    # A large photo (3000x2000): compression shrinks it to the user's size (1024 by default) on the longest side.
    write("large.jpg", save(picture(3000, 2000).resize((300, 200)).resize((3000, 2000)), "JPEG", quality=80))

    # Small images of every supported format.
    # A tall photo (1200x4000, more than 3 times as tall as wide): compression measures the short side (CORE-IMG-14).
    # Noise, so that the WebP is clearly smaller than the JPEG.
    noise = Image.merge("RGB", [Image.effect_noise((1200, 4000), 40 + 10 * band) for band in range(3)])
    write("tall.jpg", save(noise, "JPEG", quality=60))

    write("small.png", save(picture(30, 20), "PNG"))
    write("still.webp", save(picture(30, 20), "WEBP", quality=90))
    write("still.gif", save(picture(30, 20).convert("P"), "GIF"))
    write("still.avif", subprocess_avif(picture(30, 20)))

    # Already tiny and well compressed: a WebP conversion would be larger, so the original stays.
    write("tiny.png", save(Image.new("RGB", (4, 4), (0, 0, 0)), "PNG", optimize=True))

    # Animated images: never compressed, animated preview where libvips reads the animation.
    f = frames(3)
    write("animated.gif", save(f[0], "GIF", save_all=True, append_images=f[1:], duration=100, loop=0))
    write("animated.webp", save(f[0], "WEBP", save_all=True, append_images=f[1:], duration=100, loop=0))
    write("animated.png", save(f[0], "PNG", save_all=True, append_images=f[1:], duration=100, loop=0))

    # Refused files.
    write("drawing.svg", b'<?xml version="1.0"?>\n<svg xmlns="http://www.w3.org/2000/svg" width="10" height="10">'
                         b'<script>alert(1)</script></svg>\n')
    write("photo.heic", heic_header())
    write("notes.txt", b"Just some text, not an image.\n")
    full = save(picture(60, 40), "JPEG", quality=95)
    write("broken.jpg", full[: len(full) // 2])
    write("huge-header.png", png_bomb_header(20000, 20000))


def subprocess_avif(image):
    """AVIF through the vips command line, because Pillow is not always built with AVIF."""
    source = OUT / "_avif-source.png"
    target = OUT / "_avif-target.avif"
    image.save(source)
    subprocess.run(["vips", "heifsave", str(source), str(target), "--compression", "av1"], check=True)
    data = target.read_bytes()
    source.unlink()
    target.unlink()
    return data


def heic_header():
    """The start of a HEIC file (ftyp box with brand heic): enough to be recognized and refused."""
    brands = b"heic" + struct.pack(">I", 0) + b"mif1heic"
    box = struct.pack(">I", 8 + len(brands)) + b"ftyp" + brands
    return box + b"\x00" * 64


def png_bomb_header(width, height):
    """A valid, tiny PNG that claims 400 megapixels: refused from the header, before anything is unpacked."""

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 0, 0, 0, 0)
    row = b"\x00" + b"\x00" * width
    idat = zlib.compress(row * 4, 9)  # only 4 rows: the file is broken anyway beyond the header
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", idat) + chunk(b"IEND", b"")


if __name__ == "__main__":
    main()
