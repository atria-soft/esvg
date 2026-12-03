package org.atriasoft.esvg;

import java.awt.Shape;
import java.util.HashMap;
import java.util.Map;

import org.atriasoft.esvg.font.Glyph;
import org.atriasoft.esvg.raster.GlyphRaster;
import org.atriasoft.esvg.raster.GlyphRenderer;
import org.atriasoft.etk.Uri;
import org.atriasoft.etk.math.Vector2f;
import org.atriasoft.etk.math.Vector2i;
import org.atriasoft.etk.util.Pair;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// https://www.w3.org/TR/SVGTiny12/fonts.html

/*
                             |            |          |            |
                             |            |          |            |
                             |            |          |            |
                      Y      |            |          |            |
                      ^      |------------|          |------------|
                      |
    advance.y:   /->  |
                 |    |
                 |    |
 sizeTex.x /->   |    |         |------------|          |------------|
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           |     |    |         |     A      |          |     G      |
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           |     |    |         |            |          |            |
           \->   |    |         |------------|          |------------|
        /-->     |    |
        \-->     \->  |
  bearing.y           |
                      |>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>>   X
                           <------------------------> : advance.x
                                <------------> : sizeTexture.x
                           <---> : bearing.x



                                                         _
                              *----------------------*   ^ ==> calculateFontRealHeight(fontSize);
                              |                      |   |   ^ ==> getAscent();
                              |                      |   |   |    _
                              |          /\          |   |   |    ^ ==> Font Height (height of a capital letter) = fontSize
                              |         /  \         |   |   |    |
                              |        /    \        |   |   |    |
                              |       /------\       |   |   |    |
                              |      /        \      |   |   |    |
                              |     /          \     |   |___|____|________________________==> render line
                              |                      |   |                ^
                              |                      |   |                |
                              |                      |   |                |==> getDescent();
                              |                      |   |                |
                              *----------------------*   |                |


*/

/**
 * Represents an SVG font loaded from an SVG font file.
 * <p>
 * Provides font metric calculations, glyph access, and text rendering.
 * Use {@link #load(Uri)} to create instances from SVG font files.
 */
public class SvgFont {
	static final Logger LOGGER = LoggerFactory.getLogger(SvgFont.class);

	// -- Font metadata (package-private for SvgFontLoader) --
	int ascent = 800;
	/** Bounding box of all the glyphs (xMin yMin xMax yMax), null when the font-face declares none. */
	int[] bbox = null;
	int capHeight = 662;
	int descent = -200;
	String fontFamily = "unknown";
	String fontStretch = "normal";
	int fontWeight = 400;
	final Map<Integer, Glyph> glyphs = new HashMap<>();
	boolean hasKerning = false;
	int horizAdvX = 100;
	Glyph missingGlyph = null;
	int[] panose1 = { 2, 2, 6, 3, 5, 4, 5, 2, 3, 4 };
	int underlinePosition = -150;
	int underlineThickness = 50;
	Pair<Integer, Integer> unicodeRange = new Pair<>(0x0020, 0x1F093);
	int unitsPerEm = 1000;
	int xHeight = 450;
	/** Lowest and highest point of the glyphs in font units, measured on first use when no bbox is declared. */
	private volatile int[] glyphsVerticalBounds = null;

	/** Package-private constructor — use {@link #load(Uri)} to create instances. */
	SvgFont() {}

	// ========================================================================
	// Factory
	// ========================================================================

	/**
	 * Load an SVG font from a URI.
	 * @param uri URI of the SVG font file
	 * @return the loaded font, or null on error
	 */
	public static SvgFont load(final Uri uri) {
		return SvgFontLoader.load(uri);
	}

	// ========================================================================
	// Font metrics
	// ========================================================================

	/**
	 * Get the real pixel height for all characters at the given font size.
	 * @param fontSize the requested font size
	 * @return the actual rendering height in pixels
	 */
	public int calculateFontRealHeight(final int fontSize) {
		return fontSize * this.unitsPerEm / this.capHeight;
	}

	/**
	 * Calculate the font size needed to achieve a specific pixel height.
	 * @param fontHeight the desired height in pixels
	 * @return the font size to use
	 */
	public float calculateFontSizeWithHeight(final float fontHeight) {
		return fontHeight * this.capHeight / this.unitsPerEm;
	}

	/**
	 * Get the rendering offset for proper baseline positioning: the height of the glyph raster above the
	 * baseline. It counts the rows the raster has above the em box ({@link #calculateRasterExtraTop(int)}),
	 * so that a glyph lands on the same baseline whatever room its raster keeps for the accents.
	 * @param fontSize the font size
	 * @return the offset vector to apply
	 */
	public Vector2f calculateRenderOffset(final int fontSize) {
		final int realSize = calculateFontRealHeight(fontSize);
		final float deltaY = realSize * this.ascent / this.unitsPerEm + calculateRasterExtraTop(fontSize);
		return new Vector2f(0, deltaY);
	}

	/**
	 * Rows of pixels a glyph raster has above the em box (above {@code descent + unitsPerEm}): room for the
	 * parts of the glyphs higher than the ascent, the accents of the capitals (É reaches 890 in FreeSerif,
	 * whose ascent is 800). Whole pixels, so the glyph keeps the place it has in the em box to the subpixel.
	 * @param fontSize the font size
	 * @return the number of rows, 0 when no glyph goes higher than the em box
	 */
	public int calculateRasterExtraTop(final int fontSize) {
		return ceilPixels(getGlyphsMaxY() - (this.descent + this.unitsPerEm), fontSize);
	}

	/**
	 * Rows of pixels a glyph raster has under the em box (under {@code descent}): room for the descenders
	 * lower than the descent.
	 * @param fontSize the font size
	 * @return the number of rows, 0 when no glyph goes lower than the em box
	 */
	public int calculateRasterExtraBottom(final int fontSize) {
		return ceilPixels(this.descent - getGlyphsMinY(), fontSize);
	}

	/**
	 * Height in pixels of every glyph raster: the em box ({@link #calculateFontRealHeight(int)}) and the rows
	 * above and under it that the highest and the lowest glyph of the font need.
	 * @param fontSize the font size
	 * @return the height of a glyph raster in pixels
	 */
	public int calculateRasterHeight(final int fontSize) {
		return calculateFontRealHeight(fontSize) + calculateRasterExtraTop(fontSize) + calculateRasterExtraBottom(fontSize);
	}

	/** Pixels, rounded up, that a distance in font units takes at a font size (0 for a distance under 0). */
	private int ceilPixels(final int fontUnits, final int fontSize) {
		if (fontUnits <= 0) {
			return 0;
		}
		final int realSize = calculateFontRealHeight(fontSize);
		// integers: 250 units at 16 px per 1000 are 4 px, not the 4.0000002 of a float product rounded up to 5
		return (fontUnits * realSize + this.unitsPerEm - 1) / this.unitsPerEm;
	}

	/**
	 * Calculate the scale factor from font units to pixels.
	 * @param fontSize the font size
	 * @return the scale factor
	 */
	public float calculateScaleFactor(final int fontSize) {
		final int realSize = calculateFontRealHeight(fontSize);
		return (float) realSize / (float) this.unitsPerEm;
	}

	/**
	 * @deprecated Use {@link #calculateScaleFactor(int)} instead.
	 */
	@Deprecated
	public float calculateSclaleFactor(final int fontSize) {
		return calculateScaleFactor(fontSize);
	}

	/**
	 * Calculate the bounding box size for a text string.
	 * @param fontSize the font size
	 * @param data the text string
	 * @return the bounding box size in pixels
	 */
	public Vector2i calculateTextSize(final int fontSize, final String data) {
		final int widthOut = calculateWidth(data, fontSize, true);
		final int realSize = calculateFontRealHeight(fontSize);
		return new Vector2i(widthOut, realSize);
	}

	/**
	 * Calculate the pixel width of a single character.
	 * @param unicodeValue the character code point
	 * @param fontSize the font size
	 * @return the width in pixels
	 */
	public int calculateWidth(final int unicodeValue, final int fontSize) {
		final Glyph glyph = getGlyph(unicodeValue);
		if (glyph == null) {
			return 0;
		}
		final int realSize = calculateFontRealHeight(fontSize);
		final float scale = (float) realSize / (float) this.unitsPerEm;
		return (int) (glyph.getHorizAdvX() * scale);
	}

	/**
	 * Calculate the pixel width of a text string (with kerning).
	 * @param data the text string
	 * @param fontSize the font size
	 * @return the width in pixels
	 */
	public int calculateWidth(final String data, final int fontSize) {
		return calculateWidth(data, fontSize, true);
	}

	/**
	 * Calculate the pixel width of a text string.
	 * @param data the text string
	 * @param fontSize the font size
	 * @param withKerning true to apply kerning adjustments
	 * @return the width in pixels
	 */
	public int calculateWidth(final String data, final int fontSize, final boolean withKerning) {
		final int realSize = calculateFontRealHeight(fontSize);
		final float scale = (float) realSize / (float) this.unitsPerEm;
		float offsetWriting = 0;
		int lastValue = 0;
		for (final char uVal : data.toCharArray()) {
			final Glyph glyph = getGlyph(uVal);
			if (glyph == null) {
				lastValue = uVal;
				continue;
			}
			if (withKerning) {
				offsetWriting -= glyph.getKerning(lastValue) * scale;
				lastValue = uVal;
			}
			final float advanceX = glyph.getHorizAdvX() * scale;
			offsetWriting += advanceX;
		}
		return (int) offsetWriting;
	}

	/**
	 * Get the rendering size of a specific glyph based on its actual bounding box.
	 * <p>
	 * Unlike {@link #calculateWidth(int, int)} which returns the advance width,
	 * this method returns the actual rendered size needed to fully display the glyph
	 * without clipping. The height is the one of every raster of the font,
	 * {@link #calculateRasterHeight(int)}: the accents above the ascent included.
	 * @param unicodeValue the character code point
	 * @param fontSize the font size
	 * @return the rendering size in pixels
	 */
	public Vector2i calculateWidthRendering(final Integer unicodeValue, final int fontSize) {
		final int rasterHeight = calculateRasterHeight(fontSize);
		final Glyph glyph = getGlyph(unicodeValue);
		if (glyph == null) {
			return new Vector2i(0, rasterHeight);
		}
		final int realSize = calculateFontRealHeight(fontSize);
		final float scale = (float) realSize / (float) this.unitsPerEm;
		final Shape shape = glyph.getShape();
		if (shape != null) {
			final java.awt.geom.Rectangle2D bounds = shape.getBounds2D();
			// Account for shapes extending left of origin (minX < 0)
			final double minX = Math.min(0, bounds.getMinX());
			final double maxX = Math.max(glyph.getHorizAdvX(), bounds.getMaxX());
			final int shapeWidth = (int) Math.ceil((maxX - minX) * scale);
			return new Vector2i(Math.max(1, shapeWidth), rasterHeight);
		}
		return new Vector2i(calculateWidth(unicodeValue, fontSize), rasterHeight);
	}

	/**
	 * Get the left-side bearing offset for a glyph (how far the shape extends left of the origin).
	 * Used by the renderer to shift the glyph right so it doesn't clip.
	 * @param unicodeValue the character code point
	 * @return the offset in font units (0 or positive), to be added as a translation
	 */
	public float getGlyphLeftOverhang(final int unicodeValue) {
		final Glyph glyph = getGlyph(unicodeValue);
		if (glyph == null) {
			return 0;
		}
		final Shape shape = glyph.getShape();
		if (shape == null) {
			return 0;
		}
		final double minX = shape.getBounds2D().getMinX();
		if (minX < 0) {
			return (float) -minX;
		}
		return 0;
	}

	// ========================================================================
	// Glyph access
	// ========================================================================

	/**
	 * Get a glyph by Unicode value. Returns the missing glyph if not found.
	 * @param glyphIndex the Unicode code point
	 * @return the glyph, the missing glyph fallback, or null if no missing glyph is defined
	 */
	public Glyph getGlyph(final int glyphIndex) {
		final Glyph out = this.glyphs.get(glyphIndex);
		if (out == null) {
			return this.missingGlyph;
		}
		return out;
	}

	/**
	 * Get a glyph by Unicode value. Returns null if not found.
	 * @param glyphIndex the Unicode code point
	 * @return the glyph, or null
	 */
	public Glyph getGlyphNullIfMissing(final int glyphIndex) {
		return this.glyphs.get(glyphIndex);
	}

	/**
	 * Get the number of glyphs in this font.
	 * @return the glyph count
	 */
	public int getNumGlyphs() {
		return this.glyphs.size();
	}

	// ========================================================================
	// Font properties
	// ========================================================================

	/** Maximum accented height above baseline (in font units). */
	public int getAscent() {
		return this.ascent;
	}

	/** Maximum depth below baseline (in font units, typically negative). */
	public int getDescent() {
		return this.descent;
	}

	/**
	 * Highest point of the glyphs above the baseline (in font units), never under the em box: the yMax of the
	 * font-face {@code bbox}, else measured on the glyphs. Higher than {@link #getAscent()} in most fonts: the
	 * ascent leaves the accents of the capitals out.
	 * @return the highest point of the font
	 */
	public int getGlyphsMaxY() {
		return Math.max(this.descent + this.unitsPerEm, getGlyphsVerticalBounds()[1]);
	}

	/**
	 * Lowest point of the glyphs (in font units, negative under the baseline), never above the descent: the
	 * yMin of the font-face {@code bbox}, else measured on the glyphs.
	 * @return the lowest point of the font
	 */
	public int getGlyphsMinY() {
		return Math.min(this.descent, getGlyphsVerticalBounds()[0]);
	}

	/** The {yMin, yMax} of the glyphs: the declared bbox, else the bounds of all the glyph shapes (once). */
	private int[] getGlyphsVerticalBounds() {
		int[] bounds = this.glyphsVerticalBounds;
		if (bounds != null) {
			return bounds;
		}
		synchronized (this) {
			bounds = this.glyphsVerticalBounds;
			if (bounds == null) {
				bounds = measureGlyphsVerticalBounds();
				this.glyphsVerticalBounds = bounds;
			}
		}
		return bounds;
	}

	private int[] measureGlyphsVerticalBounds() {
		if (this.bbox != null && this.bbox.length == 4) {
			return new int[] { this.bbox[1], this.bbox[3] };
		}
		double minY = this.descent;
		double maxY = this.descent + this.unitsPerEm;
		for (final Glyph glyph : this.glyphs.values()) {
			final Shape shape = glyph.getShape();
			if (shape == null || shape.getBounds2D().isEmpty()) {
				continue;
			}
			minY = Math.min(minY, shape.getBounds2D().getMinY());
			maxY = Math.max(maxY, shape.getBounds2D().getMaxY());
		}
		return new int[] { (int) Math.floor(minY), (int) Math.ceil(maxY) };
	}

	/** Default horizontal advance width (in font units). */
	public int getHorizAdvX() {
		return this.horizAdvX;
	}

	/** Font coordinate system size (units per em). */
	public float getUnitsPerEm() {
		return this.unitsPerEm;
	}

	/** Whether this font has kerning data. */
	public boolean hasKerning() {
		return this.hasKerning;
	}

	// ========================================================================
	// Rendering (delegates to GlyphRenderer)
	// ========================================================================

	/**
	 * Calculate the raster size for a glyph with optional synthetic bold/italic.
	 * @param unicodeValue the Unicode code point
	 * @param fontSize the font size in pixels
	 * @param syntheticBold true if synthetic bold will be applied
	 * @param syntheticItalic true if synthetic italic will be applied
	 * @return the raster dimensions, or null if the glyph has no shape
	 */
	public Vector2i calculateRasterSize(final int unicodeValue, final int fontSize,
			final boolean syntheticBold, final boolean syntheticItalic) {
		return GlyphRenderer.calculateRasterSize(this, unicodeValue, fontSize, syntheticBold, syntheticItalic);
	}

	/**
	 * Render a single glyph to a grayscale raster.
	 * @param unicodeValue the Unicode code point to render
	 * @param fontSize the font size in pixels
	 * @return the rendered raster, or null if the glyph has no shape
	 */
	public GlyphRaster render(final int unicodeValue, final int fontSize) {
		return GlyphRenderer.renderGlyph(this, unicodeValue, fontSize);
	}

	/**
	 * Render a single glyph to a grayscale raster with optional synthetic bold/italic.
	 * <p>
	 * Used when the font does not have native bold or italic variants.
	 * @param unicodeValue the Unicode code point to render
	 * @param fontSize the font size in pixels
	 * @param syntheticBold true to apply synthetic bold (stroke + fill)
	 * @param syntheticItalic true to apply synthetic italic (shear transform)
	 * @return the rendered raster, or null if the glyph has no shape
	 */
	public GlyphRaster render(final int unicodeValue, final int fontSize,
			final boolean syntheticBold, final boolean syntheticItalic) {
		return GlyphRenderer.renderGlyph(this, unicodeValue, fontSize, syntheticBold, syntheticItalic);
	}

	/**
	 * Render a text string to a grayscale raster (with kerning).
	 * @param data the text to render
	 * @param fontSize the font size in pixels
	 * @return the rendered raster
	 */
	public GlyphRaster render(final String data, final int fontSize) {
		return GlyphRenderer.renderString(this, data, fontSize, true);
	}

	/**
	 * Render a text string to a grayscale raster.
	 * @param data the text to render
	 * @param fontSize the font size in pixels
	 * @param withKerning true to apply kerning adjustments
	 * @return the rendered raster
	 */
	public GlyphRaster render(final String data, final int fontSize, final boolean withKerning) {
		return GlyphRenderer.renderString(this, data, fontSize, withKerning);
	}
}
