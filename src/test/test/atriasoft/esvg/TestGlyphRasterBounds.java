package test.atriasoft.esvg;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.atriasoft.esvg.Esvg;
import org.atriasoft.esvg.SvgFont;
import org.atriasoft.esvg.raster.GlyphRaster;
import org.atriasoft.etk.Uri;
import org.atriasoft.etk.math.Vector2i;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The raster of a glyph holds all of it: the accents of the capitals rise above the ascent (É reaches 890 in
 * FreeSerif, whose ascent is 800) and used to be cut at the top of the em box.
 */
class TestGlyphRasterBounds {
	private static final int SIZE = 12;
	private static SvgFont serif;
	private static SvgFont mono;

	@BeforeAll
	static void loadFonts() {
		Esvg.init();
		TestGlyphRasterBounds.serif = SvgFont.load(new Uri("FONTS", "FreeSherif.svg", "esvg"));
		TestGlyphRasterBounds.mono = SvgFont.load(new Uri("FONTS", "FreeMono.svg", "esvg"));
		Assertions.assertNotNull(TestGlyphRasterBounds.serif);
		Assertions.assertNotNull(TestGlyphRasterBounds.mono);
	}

	/** Highest row (rows counted from the bottom of the raster) holding ink, -1 when there is none. */
	private static int topInkRow(final GlyphRaster raster) {
		for (int y = raster.getHeight() - 1; y >= 0; y--) {
			for (int x = 0; x < raster.getWidth(); x++) {
				if (raster.get(x, y) > 0.0f) {
					return y;
				}
			}
		}
		return -1;
	}

	/** The raster as esvg drew it before: the em box only, from the descent up. */
	private static GlyphRaster emBoxRaster(final SvgFont font, final char glyph, final int width) {
		final int realSize = font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE);
		final float scale = (float) realSize / font.getUnitsPerEm();
		final BufferedImage image = new BufferedImage(width, realSize, BufferedImage.TYPE_BYTE_GRAY);
		final Graphics2D g2d = image.createGraphics();
		g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g2d.setColor(java.awt.Color.WHITE);
		final AffineTransform tx = new AffineTransform();
		tx.scale(scale, scale);
		tx.translate(font.getGlyphLeftOverhang(glyph), -font.getDescent());
		g2d.setTransform(tx);
		g2d.fill(font.getGlyph(glyph).getShape());
		g2d.dispose();
		final GlyphRaster raster = new GlyphRaster(new Vector2i(width, realSize));
		for (int y = 0; y < realSize; y++) {
			for (int x = 0; x < width; x++) {
				raster.set(new Vector2i(x, y), image.getRaster().getSample(x, y, 0) / 255.0f);
			}
		}
		return raster;
	}

	@Test
	void theAccentOfACapitalIsAboveTheOldTopOfTheRaster() {
		final SvgFont font = TestGlyphRasterBounds.serif;
		final GlyphRaster raster = font.render('É', TestGlyphRasterBounds.SIZE);
		Assertions.assertEquals(font.calculateRasterHeight(TestGlyphRasterBounds.SIZE), raster.getHeight());
		// the old raster stopped at the top of the em box: 800 above the baseline, row realSize from the descent
		final int oldTop = font.calculateRasterExtraBottom(TestGlyphRasterBounds.SIZE)
				+ font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE);
		Assertions.assertTrue(topInkRow(raster) >= oldTop,
				"no ink above row " + oldTop + ": the accent of É is cut, top ink row " + topInkRow(raster));
		// the plain E stays under it
		Assertions.assertTrue(topInkRow(font.render('E', TestGlyphRasterBounds.SIZE)) < oldTop);
	}

	@Test
	void aGlyphKeepsItsPlaceInTheEmBox() {
		final SvgFont font = TestGlyphRasterBounds.serif;
		final int extraBottom = font.calculateRasterExtraBottom(TestGlyphRasterBounds.SIZE);
		final int realSize = font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE);
		for (final char glyph : new char[] { 'E', 'É', 'g', 'À' }) {
			final GlyphRaster raster = font.render(glyph, TestGlyphRasterBounds.SIZE);
			final GlyphRaster old = emBoxRaster(font, glyph, raster.getWidth());
			for (int y = 0; y < realSize; y++) {
				for (int x = 0; x < raster.getWidth(); x++) {
					Assertions.assertEquals(old.get(x, y), raster.get(x, y + extraBottom), 0.01f,
							"glyph " + glyph + " moved in its em box at x=" + x + " y=" + y);
				}
			}
		}
	}

	@Test
	void theRenderOffsetCountsTheRowsAboveTheEmBox() {
		final SvgFont font = TestGlyphRasterBounds.serif;
		final int realSize = font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE);
		final int extraTop = font.calculateRasterExtraTop(TestGlyphRasterBounds.SIZE);
		Assertions.assertTrue(extraTop > 0, "FreeSerif has glyphs above its ascent (bbox up to 934)");
		Assertions.assertEquals(realSize * font.getAscent() / (int) font.getUnitsPerEm() + extraTop,
				font.calculateRenderOffset(TestGlyphRasterBounds.SIZE).y(), 0.0f);
		Assertions.assertEquals(realSize + extraTop + font.calculateRasterExtraBottom(TestGlyphRasterBounds.SIZE),
				font.calculateRasterHeight(TestGlyphRasterBounds.SIZE));
		Assertions.assertEquals(font.calculateRasterHeight(TestGlyphRasterBounds.SIZE),
				font.calculateWidthRendering((int) 'É', TestGlyphRasterBounds.SIZE).y());
	}

	@Test
	void theRasterSizeIsTheSizeOfTheRenderedRaster() {
		final SvgFont font = TestGlyphRasterBounds.serif;
		for (final boolean bold : new boolean[] { false, true }) {
			for (final boolean italic : new boolean[] { false, true }) {
				final GlyphRaster raster = font.render('É', TestGlyphRasterBounds.SIZE, bold, italic);
				Assertions.assertEquals(new Vector2i(raster.getWidth(), raster.getHeight()),
						font.calculateRasterSize('É', TestGlyphRasterBounds.SIZE, bold, italic),
						"bold=" + bold + " italic=" + italic);
			}
		}
	}

	@Test
	void aStringHoldsTheAccentsOfItsCapitals() {
		final SvgFont font = TestGlyphRasterBounds.serif;
		final GlyphRaster raster = font.render("Échap", TestGlyphRasterBounds.SIZE, false);
		Assertions.assertEquals(font.calculateRasterHeight(TestGlyphRasterBounds.SIZE), raster.getHeight());
		Assertions.assertTrue(topInkRow(raster) >= font.calculateRasterExtraBottom(TestGlyphRasterBounds.SIZE)
				+ font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE));
	}

	@Test
	void withoutABboxTheBoundsAreMeasuredOnTheGlyphs(@TempDir final Path folder) throws IOException {
		final Path file = folder.resolve("NoBbox.svg");
		Files.writeString(file, """
				<svg xmlns="http://www.w3.org/2000/svg"><defs><font id="NoBbox" horiz-adv-x="500">
				<font-face font-family="NoBbox" units-per-em="1000" ascent="800" descent="-200" cap-height="700"/>
				<glyph glyph-name="E" unicode="E" horiz-adv-x="500" d="M0 0h400v700h-400z"/>
				<glyph glyph-name="Eacute" unicode="&#xc9;" horiz-adv-x="500" d="M0 0h400v700h-400zM100 760h200v190h-200z"/>
				<glyph glyph-name="g" unicode="g" horiz-adv-x="500" d="M0 -260h400v700h-400z"/>
				</font></defs></svg>
				""");
		final SvgFont font = SvgFont.load(new Uri("FILE", file.toString()));
		Assertions.assertNotNull(font);
		Assertions.assertEquals(950, font.getGlyphsMaxY());
		Assertions.assertEquals(-260, font.getGlyphsMinY());
	}

	@Test
	void aFontWhoseGlyphsStayInTheEmBoxKeepsItsRaster() {
		// FreeMono: bbox -200 .. 800, the em box
		final SvgFont font = TestGlyphRasterBounds.mono;
		Assertions.assertEquals(0, font.calculateRasterExtraTop(TestGlyphRasterBounds.SIZE));
		Assertions.assertEquals(0, font.calculateRasterExtraBottom(TestGlyphRasterBounds.SIZE));
		Assertions.assertEquals(font.calculateFontRealHeight(TestGlyphRasterBounds.SIZE),
				font.render('É', TestGlyphRasterBounds.SIZE).getHeight());
	}
}
