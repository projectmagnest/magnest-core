# Image processing

[Back to storage](index.md)

How an uploaded image becomes a stored file with previews (PRD
[saving images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md), CORE-IMG-3,
4, 5, 8, 9, 14), and how a stored original is compressed later
([compressing saved images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/compressing-saved-images.md),
CORE-COMP-3 to 5).

## Two steps

Content calls `ImageUploads.receive(stream)`, decides (duplicates, CORE-IMG-7), then `store(image, mode, settings)` or
`discard(image)`. A duplicate is therefore never kept on the server while the user decides.

### Receive (`ReceiveImageUseCase`)

1. The body is streamed into `tmp/<token>/upload`; SHA-256 and size are computed on the way. Beyond
   `magnest.images.max-file-size` (35 MB) the rest is read but not written, so the client still gets the answer:
   `storage.image-too-large`.
2. The format comes from the first 64 bytes (`ImageSniffer`), never from the name: JPEG, PNG, GIF, WebP, AVIF
   (ISO media brands `avif`/`avis`). HEIC/HEIF brands → `storage.image-heic` (the web app says "save it as JPEG
   first"); SVG and everything else → `storage.image-unsupported`.
3. The header is read with the loader of exactly that format (`jpegload`, `pngload`, `gifload`, `webpload`,
   `heifload`): width, height, EXIF orientation, frames. Nothing is unpacked. More than
   `magnest.images.max-pixels` (100 MP) for one frame → `storage.image-too-many-pixels`. A header libvips cannot
   read → `storage.image-unreadable`.
4. Animated = more than one frame (GIF, WebP), an `acTL` chunk before the image data (APNG, which libvips reads as
   one frame), or the AVIF brand `avis`.

Width and height are reported as the image is shown: orientations 5–8 swap them.

### Store (`StoreImageUseCase`)

1. **Compressed** and not animated: `thumbnail` to the target size of the owner's settings (`CompressionSettings`:
   longest side 1024, 1080 or 1280 px, see [target size](#target-size)), never enlarged, shrinking while loading,
   turning the image the right way up and resetting the orientation tag; `webpsave` with the owner's quality as `Q`
   (90, 95 or 100) and `smart_subsample`. libvips keeps EXIF, XMP and the colour profile by default, so the date and
   place of a photo stay. If the WebP is not smaller than the upload, the original is kept. The stored image carries
   `CompressionDetails` (settings used, width, height and size of the upload), which content records.
2. If a stored file with the same `sha256` exists, it is reused (claimed again) and nothing is written.
3. Previews: `thumbnail` 400 and 1200 px wide (height unlimited, never enlarged, turned the right way up, first
   frame), WebP Q 80, only the colour profile kept (`keep=icc`: no camera details or places in previews). Animated
   GIF and WebP also get an animated 400 px WebP (`[n=-1]`), shown in the grid on hover (CORE-IMG-9). Animated PNG
   and AVIF sequences keep still previews: libvips cannot read their animation; the item view plays the stored file.
4. Files are moved into place (stored file first), then the row is inserted with `ON CONFLICT (sha256) DO NOTHING`.
   If another upload stored the same content at that moment, its file is used and ours is deleted.

### Target size

`domain/Compression.targetSize(width, height, settings)`: the measured side is the longest one, except for very tall
or wide images (the long side more than 3 times the short one, as a full-page screenshot), where it is the short side,
so that text stays readable (CORE-IMG-14). The scale is the smallest of 1 (never enlarged), `maxSide / measured` and
`16383 / long side` (WebP's largest side); both sides are rounded and at least 1 px.

### Compress a stored image (`CompressStoredImageUseCase`)

`StoredFiles.compress(id, settings)` for content's "Compress" (CORE-COMP-3, 4), on the same limited processing threads
as uploads:

1. The stored file is read (`storage.image-unreadable` when it cannot be); more than one frame or an APNG answers
   `CompressionOutcome.Animated`.
2. It is compressed as above into a work folder under `tmp/`, from the size as shown.
3. A WebP that is not smaller answers `NotSmaller`; nothing is stored.
4. Otherwise it is stored like a new upload (`StoreFileUseCase`: reused if the same bytes exist, previews, a row),
   with the **`upload_sha256` of the original**, so that saving the original again is still found as a duplicate
   (CORE-COMP-5), and the details of the original. Answers `Compressed(image)`.

The work folder is deleted in every case. The original is not touched: content points the image to the new file
first and then calls `StoredFiles.releaseReplaced(id)`, which removes the original at once if nothing uses it and no
upload claimed it in the last 10 minutes, and answers the bytes freed (0 otherwise; the daily clean-up removes it once
unused). See [releasing files](index.md#releasing-files).

`StoredFiles.compressed(ids)` answers which files are compressed (stored fingerprint ≠ upload fingerprint), for
content's one-time record of images saved before compression details existed.

### Sizes

`StoredFiles.estimateCompressedSize(width, height, settings)` estimates the file from the target size with 0.29, 0.40
and 0.54 bytes per pixel for 90, 95 and 100 % (content caps it at the original's size). The numbers come from a test on
real images (2026-12-23, libvips 8.19): six photos of 1.2 to 10.6 MB and 5 to 30 megapixels became **159 to 345 KB**
at the default 1024 px / 95 % (99 to 236 KB at 90 %, up to 677 KB at 1280 px / 100 %), inside the PRD's aim of about
200 to 700 KB. A window screenshot became 168 KB. A full-page screenshot of 1042 × 9460 stays 1024 × 9297 by the
short-side rule and becomes 1.0 to 1.9 MB: it holds about eleven screens, and smaller would make the text unreadable;
as a JPEG at 100 % it would grow, so the original is kept. `effort=6` saved 3 % for half again as much processor time
and is not used.

Running the test again: put images in a folder and run
`MAGNEST_SIZE_TEST_DIR=<folder> ./gradlew :modules:storage:storage-impl:componentTest --tests '*CompressionSizeReport*' --rerun`;
the table is written to `storage-impl/build/reports/compression-sizes.md` (the test does nothing without the
variable).

Every libvips call uses `fail_on=truncated`: a cut-off file fails (`storage.image-unreadable`) instead of
becoming a grey area. The libvips operation cache is off (a server reads each file once).

## Threads

Processing runs on a fixed pool of platform threads (`magnest.images.processing-threads`, default half of the
processors), and the request's virtual thread waits for it. Native calls would otherwise hold on to the carrier
threads of virtual threads. libvips itself uses several threads for one image.

## Security

- Only content recognized by `ImageSniffer` reaches libvips, and headers are read with the loader of that format,
  so no other libvips loader (SVG, PDF, …) is used for a header. `thumbnail` picks its loader by content too, and
  the content is already known to be one of the five formats.
- The pixel limit is checked before anything is unpacked (decompression bombs).
- Previews carry no EXIF or XMP.

## Libraries

- Binding: `com.lopcode.vips-ffm:vips-ffm-core` (Apache-2.0), Java FFM, needs `--enable-native-access=ALL-UNNAMED`
  (set for tests, `bootRun`, the image and `magnest-admin`).
- Native: libvips 8.x with libheif (AVIF through dav1d). Docker: `apk add vips vips-heif`, HEVC decoder removed (see
  [third-party licences](../../../docker/docs/third-party-licences.md)). Developers: `brew install vips`.

## Test images

`storage-impl/src/componentTest/resources/images/`, made by `scripts/make-image-fixtures.py` (Pillow + vips): a
turned photo with date and place, a large photo, a tall photo (short-side rule), small images of every format, animated GIF/WebP/PNG, and refused
files (SVG with a script, HEIC header, text, cut-off JPEG, a PNG claiming 400 megapixels).
