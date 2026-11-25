#!/usr/bin/python
import realog.debug as debug
import lutin.tools as tools
import realog.debug as debug
import lutin.image as image
import os
import lutin.multiprocess as lutinMultiprocess


def get_type():
	return "LIBRARY_DYNAMIC"

def get_desc():
	return "Ewol Tool Kit"

def get_licence():
	return "MPL-2"

def get_compagny_type():
	return "org"

def get_compagny_name():
	return "atria-soft"

#def get_maintainer():
#	return "authors.txt"

#def get_version():
#	return "version.txt"

def configure(target, my_module):

	my_module.add_src_file([
	    'src/org/atriasoft/esvg/Esvg.java',
	    'src/org/atriasoft/esvg/SvgFont.java',
	    'src/org/atriasoft/esvg/SvgFontCache.java',
	    'src/org/atriasoft/esvg/SvgFontLoader.java',
	    'src/org/atriasoft/esvg/font/Glyph.java',
	    'src/org/atriasoft/esvg/font/Kerning.java',
	    'src/org/atriasoft/esvg/internal/SvgPathParser.java',
	    'src/org/atriasoft/esvg/internal/dto/DefsDto.java',
	    'src/org/atriasoft/esvg/internal/dto/FontDto.java',
	    'src/org/atriasoft/esvg/internal/dto/FontFaceDto.java',
	    'src/org/atriasoft/esvg/internal/dto/GlyphDto.java',
	    'src/org/atriasoft/esvg/internal/dto/HKernDto.java',
	    'src/org/atriasoft/esvg/internal/dto/MissingGlyphDto.java',
	    'src/org/atriasoft/esvg/internal/dto/SvgDto.java',
	    'src/org/atriasoft/esvg/raster/GlyphRaster.java',
	    'src/org/atriasoft/esvg/raster/GlyphRenderer.java',
	    ])
	my_module.add_path('src/', type='java')
	
	my_module.add_depend([
	    'org-atriasoft-exml',
	    'org-atriasoft-pngencoder',
	    'org-atriasoft-egami',
	    ])
	
	#my_module.add_path([
	#    'lib/spotbugs-annotations-4.2.2.jar'
	#    ],
	#    type='java',
	#    export=True
	#);
	my_module.add_flag('java', "RELEASE_15_PREVIEW");
	
	return True

