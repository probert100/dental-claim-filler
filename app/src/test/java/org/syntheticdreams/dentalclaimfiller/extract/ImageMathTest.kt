package org.syntheticdreams.dentalclaimfiller.extract

import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageMathTest {
    @Test fun sampleSize_smallImageIsNotSampled() = assertEquals(1, ImageMath.sampleSizeFor(1200, 900, 1600))
    @Test fun sampleSize_justOverTwiceTarget() = assertEquals(2, ImageMath.sampleSizeFor(4000, 3000, 1600))
    @Test fun sampleSize_neverBelowTarget() = assertEquals(2, ImageMath.sampleSizeFor(6400 - 1, 4800, 1600))
    @Test fun sampleSize_fourTimesTarget() = assertEquals(4, ImageMath.sampleSizeFor(3000, 6400, 1600))

    @Test fun scaledSize_neverUpscales() = assertEquals(1200 to 900, ImageMath.scaledSize(1200, 900, 1600))
    @Test fun scaledSize_landscape() = assertEquals(1600 to 1200, ImageMath.scaledSize(4000, 3000, 1600))
    @Test fun scaledSize_portrait() = assertEquals(1200 to 1600, ImageMath.scaledSize(3000, 4000, 1600))
    @Test fun scaledSize_keepsAtLeastOnePixel() = assertEquals(1 to 1600, ImageMath.scaledSize(2, 8000, 1600))

    @Test fun exif_normal() = assertEquals(0, ImageMath.exifRotationDegrees(ExifInterface.ORIENTATION_NORMAL))
    @Test fun exif_undefined() = assertEquals(0, ImageMath.exifRotationDegrees(ExifInterface.ORIENTATION_UNDEFINED))
    @Test fun exif_90() = assertEquals(90, ImageMath.exifRotationDegrees(ExifInterface.ORIENTATION_ROTATE_90))
    @Test fun exif_180() = assertEquals(180, ImageMath.exifRotationDegrees(ExifInterface.ORIENTATION_ROTATE_180))
    @Test fun exif_270() = assertEquals(270, ImageMath.exifRotationDegrees(ExifInterface.ORIENTATION_ROTATE_270))

    @Test fun noZoomKeepsTheWholeImage() {
        assertNull(ImageMath.visibleRect(1000f, 1000f, 2000, 1000, 1f, 0f, 0f))
    }

    @Test fun zoomingInOnTheCenterKeepsTheMiddle() {
        // A 2000 x 1000 image fills a 1000 x 500 view at half size. Twice the zoom shows the middle half.
        assertEquals(CropRect(500, 250, 1500, 750), ImageMath.visibleRect(1000f, 500f, 2000, 1000, 2f, 0f, 0f))
    }

    @Test fun panningRightShowsTheLeftSide() {
        // Moving the picture right by half the view at 2x brings its left edge to the view's left edge.
        assertEquals(CropRect(0, 250, 1000, 750), ImageMath.visibleRect(1000f, 500f, 2000, 1000, 2f, 500f, 0f))
    }

    @Test fun letterboxIsNotPartOfTheCrop() {
        // A 1000 x 1000 image in a 1000 x 2000 view has bands above and below; zooming 1.5x
        // shows the full height of the image but only the middle two thirds of its width.
        assertEquals(CropRect(166, 0, 834, 1000), ImageMath.visibleRect(1000f, 2000f, 1000, 1000, 1.5f, 0f, 0f))
    }

    @Test fun panStopsAtTheEdges() {
        assertEquals(500f to 250f, ImageMath.maxPan(1000f, 500f, 2000, 1000, 2f))
        assertEquals(0f to 0f, ImageMath.maxPan(1000f, 500f, 2000, 1000, 1f))
    }
}
