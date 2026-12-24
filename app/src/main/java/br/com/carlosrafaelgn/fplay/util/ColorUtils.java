//
// FPlayAndroid is distributed under the FreeBSD License
//
// Copyright (c) 2013-2014, Carlos Rafael Gimenes das Neves
// All rights reserved.
//
// Redistribution and use in source and binary forms, with or without
// modification, are permitted provided that the following conditions are met:
//
// 1. Redistributions of source code must retain the above copyright notice, this
//    list of conditions and the following disclaimer.
// 2. Redistributions in binary form must reproduce the above copyright notice,
//    this list of conditions and the following disclaimer in the documentation
//    and/or other materials provided with the distribution.
//
// THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
// ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
// WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
// DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
// ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
// (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
// LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
// ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
// (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
// SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
//
// The views and conclusions contained in the software and documentation are those
// of the authors and should not be interpreted as representing official policies,
// either expressed or implied, of the FreeBSD Project.
//
// https://github.com/carlosrafaelgn/FPlayAndroid
//
package br.com.carlosrafaelgn.fplay.util;

public final class ColorUtils {
	public static final class HSV {
		public static double wrapHue360(double hue360) {
			hue360 %= 360.0;
			return hue360 < 0.0 ? hue360 + 360.0 : hue360;
		}

		//shortest-arc interpolation between two hues in [0, 360[
		public static double lerpHue360(double hue360_0, double hue360_1, double t) {
			double diff = hue360_1 - hue360_0;
			if (diff > 180.0)
				diff -= 360.0;
			else if (diff < -180.0)
				diff += 360.0;
			return wrapHue360(hue360_0 + diff * t);
		}

		public double h, s, v;
		
		public HSV() {
		}
		
		public HSV(double h, double s, double v) {
			this.h = h;
			this.s = s;
			this.v = v;
		}
		
		public void fromRGB(int rgb) {
			final double r = (double)((rgb >>> 16) & 0xff) / 255.0,
			g = (double)((rgb >>> 8) & 0xff) / 255.0,
			b = (double)(rgb & 0xff) / 255.0,
			max = Math.max(Math.max(r, g), b),
			min = Math.min(Math.min(r, g), b);
			h = 0;
			s = ((max == 0) ? 0 : ((max - min) / max));
			v = max;
			if (max != min) {
				if (max == r) {
					if (g >= b)
						h = (60.0 * ((g - b) / (max - min))) / 360.0;
					else
						h = ((60.0 * ((g - b) / (max - min))) + 360.0) / 360.0;
				} else if (max == g) {
					h = ((60.0 * ((b - r) / (max - min))) + 120.0) / 360.0;
				} else {
					h = ((60.0 * ((r - g) / (max - min))) + 240.0) / 360.0;
				}
			}
		}

		public int toRGBWeb(boolean invert) {
			double h = 6.0 * this.h;
			final double v = this.v * 255.0;
			int hi, r, g, b, vi;
			if (h > 5.999) h = 0;
			hi = (int)h;
			h -= (double)hi;
			r = (int)((v * (1.0 - s)) + 0.5);
			g = (int)((v * (1.0 - (h * s))) + 0.5);
			b = (int)((v * (1.0 - ((1.0 - h) * s))) + 0.5);
			vi = (int)(v + 0.5);
			switch (hi) {
			case 1:
				b = r;
				r = g;
				g = vi;
				break;
			case 2:
				g = vi;
				break;
			case 3:
				b = vi;
				break;
			case 4:
				g = r;
				r = b;
				b = vi;
				break;
			case 5:
				b = g;
				g = r;
				r = vi;
				break;
			default:
				g = b;
				b = r;
				r = vi;
				break;
			}
			if (r >= 255) r = 255;
			else r = (r & 0xf0) | (r >>> 4);
			if (g >= 255) g = 255;
			else g = (g & 0xf0) | (g >>> 4);
			if (b >= 255) b = 255;
			else b = (b & 0xf0) | (b >>> 4);
			return 0xff000000 | (invert ? ((b << 16) | (g << 8) | r) : ((r << 16) | (g << 8) | b));
		}

		public int toRGB(boolean invert) {
			double h = 6.0 * this.h;
			final double v = this.v * 255.0;
			int hi, r, g, b, vi;
			if (h > 5.999) h = 0;
			hi = (int)h;
			h -= (double)hi;
			r = (int)((v * (1.0 - s)) + 0.5);
			g = (int)((v * (1.0 - (h * s))) + 0.5);
			b = (int)((v * (1.0 - ((1.0 - h) * s))) + 0.5);
			vi = (int)(v + 0.5);
			switch (hi) {
			case 1:
				b = r;
				r = g;
				g = vi;
				break;
			case 2:
				g = vi;
				break;
			case 3:
				b = vi;
				break;
			case 4:
				g = r;
				r = b;
				b = vi;
				break;
			case 5:
				b = g;
				g = r;
				r = vi;
				break;
			default:
				g = b;
				b = r;
				r = vi;
				break;
			}
			if (r > 255) r = 255;
			if (g > 255) g = 255;
			if (b > 255) b = 255;
			return 0xff000000 | (invert ? ((b << 16) | (g << 8) | r) : ((r << 16) | (g << 8) | b));
		}

		public void toOKLab(double[] out) {
			ColorUtils.toOKLab(toRGB(false), out);
		}
	}

	public static int clamp(int val, int min, int max) {
		return Math.max(min, Math.min(val, max));
	}

	public static float clamp(float val, float min, float max) {
		return Math.max(min, Math.min(val, max));
	}

	public static double clamp(double val, double min, double max) {
		return Math.max(min, Math.min(val, max));
	}

	public static int blend(int rgb1, int rgb2, float perc1) {
		int r1 = (rgb1 >>> 16) & 0xff;
		final int r2 = (rgb2 >>> 16) & 0xff;
		int g1 = (rgb1 >>> 8) & 0xff;
		final int g2 = (rgb2 >>> 8) & 0xff;
		int b1 = rgb1 & 0xff;
		final int b2 = rgb2 & 0xff;
		final float perc2 = 1.0f - perc1;
		r1 = (int)(((float)r1 * perc1) + ((float)r2 * perc2));
		g1 = (int)(((float)g1 * perc1) + ((float)g2 * perc2));
		b1 = (int)(((float)b1 * perc1) + ((float)b2 * perc2));
		if (r1 > 255)
			r1 = 255;
		else if (r1 < 0)
			r1 = 0;
		if (g1 > 255)
			g1 = 255;
		else if (g1 < 0)
			g1 = 0;
		if (b1 > 255)
			b1 = 255;
		else if (b1 < 0)
			b1 = 0;
		return 0xff000000 | (r1 << 16) | (g1 << 8) | b1;
	}

	private static double sRGBToLinear(double c) {
		return (c <= 0.04045) ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
	}

	private static int linearToSRGB8(double c) {
		c = (c <= 0.0031308) ? (c * 12.92) : (1.055 * Math.pow(c, 1.0 / 2.4) - 0.055);
		return clamp((int)((c * 255.0) + 0.5), 0, 255);
	}

	public static double relativeLuminance(int rgb) {
		//Old version: http://www.w3.org/TR/2007/WD-WCAG20-TECHS-20070517/Overview.html#G18
		/*
		double RsRGB = (double)((rgb >>> 16) & 0xff) / 255.0,
		GsRGB = (double)((rgb >>> 8) & 0xff) / 255.0,
		BsRGB = (double)(rgb & 0xff) / 255.0,
		R, G, B;
		if (RsRGB <= 0.03928) R = RsRGB / 12.92; else R = Math.pow((RsRGB + 0.055) / 1.055, 2.4);
		if (GsRGB <= 0.03928) G = GsRGB / 12.92; else G = Math.pow((GsRGB + 0.055) / 1.055, 2.4);
		if (BsRGB <= 0.03928) B = BsRGB / 12.92; else B = Math.pow((BsRGB + 0.055) / 1.055, 2.4);
		return (0.2126 * R) + (0.7152 * G) + (0.0722 * B);
		*/

		//sRGBToLinear() uses the new definition (which is almost the same):
		//https://github.com/w3c/wcag/blob/main/guidelines/terms/20/relative-luminance.html
		return (0.2126 * sRGBToLinear((double)((rgb >>> 16) & 0xff) / 255.0)) + //r
			(0.7152 * sRGBToLinear((double)((rgb >>> 8) & 0xff) / 255.0)) + //g
			(0.0722 * sRGBToLinear((double)(rgb & 0xff) / 255.0)); //b
	}
	
	public static double contrastRatioL(double luminance1, double luminance2) {
		//http://www.w3.org/TR/2007/WD-WCAG20-TECHS-20070517/Overview.html#G18
		return (luminance1 >= luminance2) ? ((luminance1 + 0.05) / (luminance2 + 0.05)) : ((luminance2 + 0.05) / (luminance1 + 0.05));
	}
	
	public static double contrastRatio(int rgb1, int rgb2) {
		//http://www.w3.org/TR/2007/WD-WCAG20-TECHS-20070517/Overview.html#G18
		return ColorUtils.contrastRatioL(ColorUtils.relativeLuminance(rgb1), ColorUtils.relativeLuminance(rgb2));
	}
	
	@SuppressWarnings("unused")
	public static int parseHexColor(String color) {
		try {
			if (color.charAt(0) == '#')
				color = color.substring(1);
			return 0xff000000 | (0x00ffffff & Integer.parseInt(color, 16));
		} catch (Throwable ex) {
			return 0;
		}
	}
	
	public static String toHexColor(int rgb) {
		final String s = "00000" + Integer.toHexString(rgb);
		return "#" + s.substring(s.length() - 6);
	}

	public static int[] generateWebPalette31() {
		final ColorUtils.HSV hsv = new ColorUtils.HSV();
		final int[] colors = new int[31 * 5];
		hsv.h = 0.0;
		hsv.s = 0.0;
		hsv.v = 1.0; //4.0 / 4.0;
		colors[0] = hsv.toRGBWeb(false);
		hsv.v = 3.0 / 4.0;
		colors[1] = hsv.toRGBWeb(false);
		hsv.v = 2.0 / 4.0;
		colors[2] = hsv.toRGBWeb(false);
		hsv.v = 1.0 / 4.0;
		colors[3] = hsv.toRGBWeb(false);
		hsv.v = 0.0 / 4.0;
		colors[4] = hsv.toRGBWeb(false);
		for (int i = 0; i < (30 * 5); i += 5) {
			hsv.h = (double)(i * 12) / (5.0 * 360.0);
			hsv.v = 1.0;
			hsv.s = 1.0 / 3.0;
			colors[i + 5] = hsv.toRGBWeb(false);
			hsv.s = 2.0 / 3.0;
			colors[i + 6] = hsv.toRGBWeb(false);
			hsv.s = 1.0;
			colors[i + 7] = hsv.toRGBWeb(false);
			hsv.v = 2.0 / 3.0;
			colors[i + 8] = hsv.toRGBWeb(false);
			hsv.v = 1.0 / 3.0;
			colors[i + 9] = hsv.toRGBWeb(false);
		}
		return colors;
	}

	public static int fromOKLab(double[] lab) {
		final double l_ = lab[0] + 0.3963377774 * lab[1] + 0.2158037573 * lab[2];
		final double m_ = lab[0] - 0.1055613458 * lab[1] - 0.0638541728 * lab[2];
		final double s_ = lab[0] - 0.0894841775 * lab[1] - 1.2914855480 * lab[2];
		final double l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
		return (0xff000000 |
			(linearToSRGB8( 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s) << 16) | //r
			(linearToSRGB8(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s) << 8) | //g
			linearToSRGB8(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s) //b
		);
	}

	public static void toOKLab(int rgb, double[] out) {
		final double r = sRGBToLinear((double)((rgb >>> 16) & 0xff) / 255.0);
		final double g = sRGBToLinear((double)((rgb >>> 8) & 0xff) / 255.0);
		final double b = sRGBToLinear((double)(rgb & 0xff) / 255.0);
		final double l_ = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
		final double m_ = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
		final double s_ = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
		out[0] = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_;
		out[1] = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_;
		out[2] = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_;
	}
}
