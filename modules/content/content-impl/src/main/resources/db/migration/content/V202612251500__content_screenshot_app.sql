-- Content context: the app a screenshot was taken in, sent by the Android app (MOB-IMG-4). The details say
-- "Screenshot from Instagram" (CORE-ITEM-5); without it, "Screenshot". Only set together with screenshot.
ALTER TABLE content.image_item
    ADD COLUMN screenshot_app TEXT;
