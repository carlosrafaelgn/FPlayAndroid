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

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

public final class DelaunayArtGenerator {
	private static final int GRID_CELLS = 7; // 5
	private static final int GRID_POINTS = (GRID_CELLS + 1) * (GRID_CELLS + 1); // 64 points
	private static final int TOTAL_POINTS = GRID_POINTS + 3; // +3 for super-triangle vertices
	private static final int MAX_TRIANGLES = TOTAL_POINTS * 2 + 8;
	private static final int MAX_EDGES = MAX_TRIANGLES * 3;
	private static final long GOLDEN_GAMMA = 0x9e3779b97f4a7c15L;
	public static volatile long userSeed = 0;

	public static Bitmap generate(long seed, int desiredSize, Canvas canvas, Paint paint) {
		long rngState = seed ^ mix64(userSeed);
		long rnd;

		//Flat point coordinate arrays (x, y on canvas + z virtual elevation for faceted lighting)
		final float[] px = new float[TOTAL_POINTS];
		final float[] py = new float[TOTAL_POINTS];
		final float[] pz = new float[GRID_POINTS];

		final float cellSize = (float) desiredSize / GRID_CELLS;
		final float jitter = cellSize * 0.38f;
		final float maxElevation = cellSize * 0.42f;

		int ptIdx = 0;
		for (int row = 0; row <= GRID_CELLS; row++) {
			for (int col = 0; col <= GRID_CELLS; col++) {
				float x = col * cellSize;
				float y = row * cellSize;

				if (col > 0 && col < GRID_CELLS) {
					rnd = mix64(rngState += GOLDEN_GAMMA);
					x += (toFloat01(rnd) * 2.0f - 1.0f) * jitter;
				}

				if (row > 0 && row < GRID_CELLS) {
					rnd = mix64(rngState += GOLDEN_GAMMA);
					y += (toFloat01(rnd) * 2.0f - 1.0f) * jitter;
				}

				//Assign virtual height z to give each triangle a tilted 3D facet normal
				rnd = mix64(rngState += GOLDEN_GAMMA);
				pz[ptIdx] = (toFloat01(rnd) * 2.0f - 1.0f) * maxElevation;

				px[ptIdx] = x;
				py[ptIdx] = y;
				ptIdx++;
			}
		}

		//Super-triangle vertices stay at the last three indices
		final int stA = GRID_POINTS;
		final int stB = GRID_POINTS + 1;
		final int stC = GRID_POINTS + 2;
		final float margin = desiredSize * 10.0f;

		px[stA] = -margin;
		py[stA] = -margin;
		px[stB] = desiredSize + margin * 2.0f;
		py[stB] = -margin;
		px[stC] = desiredSize * 0.5f;
		py[stC] = desiredSize + margin * 2.0f;

		final int[] triA = new int[MAX_TRIANGLES];
		final int[] triB = new int[MAX_TRIANGLES];
		final int[] triC = new int[MAX_TRIANGLES];
		final float[] circumX = new float[MAX_TRIANGLES];
		final float[] circumY = new float[MAX_TRIANGLES];
		final float[] circumR2 = new float[MAX_TRIANGLES];

		final boolean[] isBad = new boolean[MAX_TRIANGLES];
		final int[] polyA = new int[MAX_EDGES];
		final int[] polyB = new int[MAX_EDGES];

		int triCount = addTriangle(0, triA, triB, triC, circumX, circumY, circumR2, px, py, stA, stB, stC);

		for (int p = 0; p < GRID_POINTS; p++) {
			final float curX = px[p];
			final float curY = py[p];

			for (int t = 0; t < triCount; t++) {
				final float dx = curX - circumX[t];
				final float dy = curY - circumY[t];
				isBad[t] = (dx * dx + dy * dy) < circumR2[t];
			}

			int polyCount = 0;
			for (int t = 0; t < triCount; t++) {
				if (!isBad[t]) continue;

				final int a = triA[t];
				final int b = triB[t];
				final int c = triC[t];

				if (isEdgeNotSharedWithOtherBad(t, a, b, triCount, isBad, triA, triB, triC)) {
					polyA[polyCount] = a;
					polyB[polyCount] = b;
					polyCount++;
				}
				if (isEdgeNotSharedWithOtherBad(t, b, c, triCount, isBad, triA, triB, triC)) {
					polyA[polyCount] = b;
					polyB[polyCount] = c;
					polyCount++;
				}
				if (isEdgeNotSharedWithOtherBad(t, c, a, triCount, isBad, triA, triB, triC)) {
					polyA[polyCount] = c;
					polyB[polyCount] = a;
					polyCount++;
				}
			}

			for (int t = triCount - 1; t >= 0; t--) {
				if (isBad[t]) {
					triCount--;
					if (t != triCount) {
						triA[t] = triA[triCount];
						triB[t] = triB[triCount];
						triC[t] = triC[triCount];
						circumX[t] = circumX[triCount];
						circumY[t] = circumY[triCount];
						circumR2[t] = circumR2[triCount];
					}
				}
			}

			for (int e = 0; e < polyCount; e++) {
				triCount = addTriangle(triCount, triA, triB, triC, circumX, circumY, circumR2, px, py, polyA[e], polyB[e], p);
			}
		}

		//Remove any triangles connected to the super-triangle vertices
		for (int t = triCount - 1; t >= 0; t--) {
			final int a = triA[t];
			final int b = triB[t];
			final int c = triC[t];
			if (a >= stA || b >= stA || c >= stA) {
				triCount--;
				if (t != triCount) {
					triA[t] = triA[triCount];
					triB[t] = triB[triCount];
					triC[t] = triC[triCount];
				}
			}
		}

		rnd = mix64(rngState += GOLDEN_GAMMA);
		final int harmonyMode = (int)((rnd >>> 32) & 0x7FFFFFFFL) % 16;

		//First, pick one of the predetermined hues
		rnd = mix64(rngState += GOLDEN_GAMMA);
		final int baseHue = (int)((rnd >>> 32) & 0x7FFFFFFFL) % 7;
		double hue360_0;
		double hue360_0range;
		switch (baseHue) {
		case 0:
			//Red
			hue360_0 = 0;
			hue360_0range = 15;
			break;
		case 1:
			//Orange
			hue360_0 = 30;
			hue360_0range = 15;
			break;
		case 2:
			//Yellow
			hue360_0 = 50;
			hue360_0range = 15;
			break;
		case 3:
			//Light green / Green
			hue360_0 = 100;
			hue360_0range = 30;
			break;
		case 4:
			//Cyan / Light blue
			hue360_0 = 170;
			hue360_0range = 40;
			break;
		case 5:
			//Blue / purple
			hue360_0 = 230;
			hue360_0range = 50;
			break;
		default:
			//Magenta
			hue360_0 = 300;
			hue360_0range = 30;
			break;
		}

		//Then, add some noise to it
		rnd = mix64(rngState += GOLDEN_GAMMA);
		hue360_0 += toFloat01(rnd) * hue360_0range;

		//Now, create a deterministic 3-stop HSV palette
		final double hue360_1;
		final double hue360_2;
		final double baseSat;
		final double baseVal;

		boolean oklabSweep = false;

		switch (harmonyMode) {
		case 0: //Analogous rich sweep (+35, +70 deg)
		case 11:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 35.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 70.0);
			baseSat = 0.72;
			baseVal = 0.84;
			break;
		case 1: //Triadic vibrant (0, +120, +240 deg)
		case 8:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 120.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 240.0);
			baseSat = 0.78;
			baseVal = 0.82;
			oklabSweep = true;
			break;
		case 2: //Triadic vibrant (0, +120, +240 deg) (rainbow-like because it is not an OKLab sweep)
		//case 14: //I moved 14 below 5, because 5 looks really great :)
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 120.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 240.0);
			baseSat = 0.78;
			baseVal = 0.82;
			break;
		case 3: //Deep jewel-tone complementary bridge (0, -45, -180 deg)
		case 15:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 - 45.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 - 180.0);
			baseSat = 0.78;
			baseVal = 0.80;
			oklabSweep = true;
			break;
		case 4: //Monochromatic, almost a single hue with a gentle drift (0, +15, +30 deg)
		case 9:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 15.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 30.0);
			baseSat = 0.72;
			baseVal = 0.80;
			break;
		case 5: //Square tetradic, sweeping across half of the wheel (0, +90, +180 deg)
		case 12:
		case 14:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 90.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 180.0);
			baseSat = 0.72;
			baseVal = 0.84;
			oklabSweep = true;
			break;
		case 6: //Wide analogous, a long smooth sweep across a third of the wheel (0, +60, +120 deg)
		case 10:
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 + 60.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 + 120.0);
			baseSat = 0.72;
			baseVal = 0.83;
			break;
		default: //(7 / 13) Sunset / synthwave progression (0, -40, -85 deg)
			hue360_1 = ColorUtils.HSV.wrapHue360(hue360_0 - 40.0);
			hue360_2 = ColorUtils.HSV.wrapHue360(hue360_0 - 85.0);
			baseSat = 0.75;
			baseVal = 0.85;
			break;
		}

		final ColorUtils.HSV hsv = new ColorUtils.HSV(hue360_0 / 360.0, baseSat, baseVal);

		final double[] lab0 = (oklabSweep ? new double[3] : null);
		final double[] lab1 = (oklabSweep ? new double[3] : null);
		final double[] lab2 = (oklabSweep ? new double[3] : null);
		final double[] lab = (oklabSweep ? new double[3] : null);
		if (oklabSweep) {
			hsv.toOKLab(lab0);
			hsv.h = hue360_1 / 360.0;
			hsv.toOKLab(lab1);
			hsv.h = hue360_2 / 360.0;
			hsv.toOKLab(lab2);
		}

		//Gradient axis angle across the image
		rnd = mix64(rngState += GOLDEN_GAMMA);
		final float gradAngle = toFloat01(rnd) * (float) (Math.PI * 2.0);
		final float gradCos = (float)Math.cos(gradAngle);
		final float gradSin = (float)Math.sin(gradAngle);

		//Directional light vector (angled from upper-left or upper-right toward viewer)
		rnd = mix64(rngState += GOLDEN_GAMMA);
		final float lightX = (toFloat01(rnd) - 0.5f) * 0.9f;
		final float lightY = -0.55f;
		final float lightZ = 0.75f;
		final float lightInvLen = 1.0f / (float) Math.sqrt(lightX * lightX + lightY * lightY + lightZ * lightZ);
		final float lx = lightX * lightInvLen;
		final float ly = lightY * lightInvLen;
		final float lz = lightZ * lightInvLen;

		final Bitmap bitmap = Bitmap.createBitmap(desiredSize, desiredSize, Bitmap.Config.RGB_565);
		canvas.setBitmap(bitmap);

		paint.setStyle(Paint.Style.FILL_AND_STROKE);
		paint.setStyle(Paint.Style.FILL_AND_STROKE);
		paint.setStrokeWidth(1.0f);

		final float invSize = 1.0f / desiredSize;
		final Path path = new Path();

		for (int t = 0; t < triCount; t++) {
			final int a = triA[t];
			final int b = triB[t];
			final int c = triC[t];

			final float ax = px[a], ay = py[a], az = pz[a];
			final float bx = px[b], by = py[b], bz = pz[b];
			final float cx = px[c], cy = py[c], cz = pz[c];

			//Normalized centroid in [-0.5, 0.5]
			final float nx = ((ax + bx + cx) * (1.0f / 3.0f)) * invSize - 0.5f;
			final float ny = ((ay + by + cy) * (1.0f / 3.0f)) * invSize - 0.5f;

			//Project centroid onto gradient axis and map to [0, 1]
			final float proj = ColorUtils.clamp((nx * gradCos + ny * gradSin) * 1.35f + 0.5f, 0.0f, 1.0f);

			//Compute 3D surface normal N = (B - A) x (C - A), oriented toward +Z (viewer)
			final float abx = bx - ax, aby = by - ay, abz = bz - az;
			final float acx = cx - ax, acy = cy - ay, acz = cz - az;

			float normX = aby * acz - abz * acy;
			float normY = abz * acx - abx * acz;
			float normZ = abx * acy - aby * acx;
			if (normZ < 0.0f) {
				normX = -normX;
				normY = -normY;
				normZ = -normZ;
			}

			final float normLenSq = normX * normX + normY * normY + normZ * normZ;
			float diffuse = 0.75f;
			if (normLenSq > 1e-6f) {
				final float invNormLen = 1.0f / (float)Math.sqrt(normLenSq);
				diffuse = (normX * lx + normY * ly + normZ * lz) * invNormLen;
			}

			//Map diffuse dot product [-1, 1] into subtle lighting contrast [-0.16, +0.16]
			final float lightDelta = ColorUtils.clamp((diffuse - 0.65f) * 0.45f, -0.18f, 0.16f);

			//Subtle vignette darkening near edges for album-cover depth
			final float distSq = nx * nx + ny * ny;
			final float vignette = distSq * 0.14f;

			final double saturationFloor;
			final double baseS;
			final double baseV;
			if (oklabSweep) {
				final double tt;
				final double[] la, lb;
				if (proj < 0.5f) {
					la = lab0;
					lb = lab1;
					tt = proj * 2.0;
				} else {
					la = lab1;
					lb = lab2;
					tt = (proj - 0.5) * 2.0;
				}
				lab[0] = la[0] + (lb[0] - la[0]) * tt;
				lab[1] = la[1] + (lb[1] - la[1]) * tt;
				lab[2] = la[2] + (lb[2] - la[2]) * tt;

				//brighten the middle of the gradient
				lab[0] += 0.06 * Math.sin(Math.PI * tt);

				hsv.fromRGB(ColorUtils.fromOKLab(lab));

				//lower the minimum from 0.3 to 0.0, because with 0.30 floor, a grey midpoint
				//would be pushed back to 30% saturation in whatever hue happens to fall out
				//there, which could look like something misplaced
				saturationFloor = 0.0;
				baseS = hsv.s;
				baseV = hsv.v;
			} else {
				//3-stop shortest-arc hue interpolation
				if (proj < 0.5f)
					hsv.h = ColorUtils.HSV.lerpHue360(hue360_0, hue360_1, proj * 2.0) / 360.0;
				else
					hsv.h = ColorUtils.HSV.lerpHue360(hue360_1, hue360_2, (proj - 0.5) * 2.0) / 360.0;

				saturationFloor = 0.3;
				baseS = baseSat;
				baseV = baseVal;
			}

			//Highlights slightly desaturate (specular sheen); shadows deepen saturation
			hsv.s = ColorUtils.clamp(baseS - lightDelta * 0.45 + vignette * 0.25, saturationFloor, 0.95);
			hsv.v = ColorUtils.clamp(baseV + lightDelta - vignette, 0.18, 0.96);

			paint.setColor(hsv.toRGB(false));

			path.reset();
			path.moveTo(ax, ay);
			path.lineTo(bx, by);
			path.lineTo(cx, cy);
			path.close();

			canvas.drawPath(path, paint);
		}

		canvas.setBitmap(null);

		return bitmap;
	}

	private static int addTriangle(int index, int[] triA, int[] triB, int[] triC, float[] circumX, float[] circumY, float[] circumR2, float[] px, float[] py, int a, int b, int c) {
		triA[index] = a;
		triB[index] = b;
		triC[index] = c;

		final float ax = px[a], ay = py[a];
		final float bx = px[b], by = py[b];
		final float cx = px[c], cy = py[c];

		final float d = 2.0f * (ax * (by - cy) + bx * (cy - ay) + cx * (ay - by));
		if (Math.abs(d) < 1e-6f) {
			circumX[index] = (ax + bx + cx) * (1.0f / 3.0f);
			circumY[index] = (ay + by + cy) * (1.0f / 3.0f);
			circumR2[index] = 0.0f;
		} else {
			final float aSq = ax * ax + ay * ay;
			final float bSq = bx * bx + by * by;
			final float cSq = cx * cx + cy * cy;

			final float ux = (aSq * (by - cy) + bSq * (cy - ay) + cSq * (ay - by)) / d;
			final float uy = (aSq * (cx - bx) + bSq * (ax - cx) + cSq * (bx - ax)) / d;
			final float dx = ax - ux;
			final float dy = ay - uy;

			circumX[index] = ux;
			circumY[index] = uy;
			circumR2[index] = dx * dx + dy * dy;
		}

		return index + 1;
	}

	private static boolean isEdgeNotSharedWithOtherBad(int selfTri, int u, int v, int triCount, boolean[] isBad, int[] triA, int[] triB, int[] triC) {
		for (int t = 0; t < triCount; t++) {
			if (t == selfTri || !isBad[t])
				continue;

			final int a = triA[t];
			final int b = triB[t];
			final int c = triC[t];

			if ((a == u && b == v) || (a == v && b == u)
				|| (b == u && c == v) || (b == v && c == u)
				|| (c == u && a == v) || (c == v && a == u)) {
				return false;
			}
		}

		return true;
	}

	//mix64 output function: the caller advances the state by GOLDEN_GAMMA
	//and passes the new state here (the state itself is never replaced by the output)
	private static long mix64(long z) {
		z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
		z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
		return z ^ (z >>> 31);
	}

	private static float toFloat01(long mixed) {
		return (mixed >>> 40) * (1.0f / (1 << 24));
	}

	//64-Bit FNV-1a Non-Cryptographic Hash
	//https://datatracker.ietf.org/doc/html/draft-eastlake-fnv
	//https://en.wikipedia.org/wiki/Fowler%E2%80%93Noll%E2%80%93Vo_hash_function
	public static long fnv1a64(String text) {
		long hash = 0xcbf29ce484222325L;
		if (text != null) {
			final int len = text.length();
			for (int i = 0; i < len; i++) {
				final char c = text.charAt(i);
				hash ^= (c & 0xffL);
				hash *= 0x100000001b3L;
				hash ^= (c >>> 8);
				hash *= 0x100000001b3L;
			}
		}
		return hash;
	}
}
