# Image processing

[Back to storage](index.md)

How an uploaded image becomes a stored file with previews (PRD
[saving images](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/saving-images.md), CORE-IMG-3,
4, 5, 8, 9).

## Two steps

Content calls `ImageUploads.receive(stream)`, decides (duplicates, CORE-IMG-7), then `store(image, mode)` or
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

1. **Compressed** and not animated: `thumbnail` to at most 2560 px on the longest side (never enlarged, shrinks
   while loading, turns the image the right way up and resets the orientation tag), `webpsave` with Q 90 and
   `smart_subsample`. libvips keeps EXIF, XMP and the colour profile by default, so the date and place of a photo
   stay. If the WebP is not smaller than the upload, the original is kept.
2. If a stored file with the same `sha256` exists, it is reused (claimed again) and nothing is written.
3. Previews: `thumbnail` 400 and 1200 px wide (height unlimited, never enlarged, turned the right way up, first
   frame), WebP Q 80, only the colour profile kept (`keep=icc`: no camera details or places in previews). Animated
   GIF and WebP also get an animated 400 px WebP (`[n=-1]`), shown in the grid on hover (CORE-IMG-9). Animated PNG
   and AVIF sequences keep still previews: libvips cannot read their animation; the item view plays the stored file.
4. Files are moved into place (stored file first), then the row is inserted with `ON CONFLICT (sha256) DO NOTHING`.
   If another upload stored the same content at that moment, its file is used and ours is deleted.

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
turned photo with date and place, a large photo, small images of every format, animated GIF/WebP/PNG, and refused
files (SVG with a script, HEIC header, text, cut-off JPEG, a PNG claiming 400 megapixels).
