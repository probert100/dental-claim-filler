package org.syntheticdreams.dentalclaimfiller.extract

import android.media.ExifInterface
import org.junit.Assert.assertEquals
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
}
