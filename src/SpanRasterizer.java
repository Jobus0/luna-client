/**
 * Runs the original scanline kernels with state owned by one raster worker.
 *
 * @author lare96
 */
final class SpanRasterizer {
    private boolean jagged;
    private boolean hClip;
    private boolean lowMemory;
    private boolean aBoolean1529;
    private int anInt1531;
    private int width;
    private int endY;
    private int halfParentHeight;
    private int[] lineOffsets;
    private int halfParentWidth;
    private int lastPixelX;
    private int[] divTable;
    private int[] anIntArray1548;

    void configure(int width, int endY, int lastPixelX, int halfParentWidth, int halfParentHeight,
                   int[] lineOffsets, int[] divTable, int[] palette) {
        this.width = width;
        this.endY = endY;
        this.lastPixelX = lastPixelX;
        this.halfParentWidth = halfParentWidth;
        this.halfParentHeight = halfParentHeight;
        this.lineOffsets = lineOffsets;
        this.divTable = divTable;
        anIntArray1548 = palette;
    }

    void state(int flags, int alpha) {
        hClip = (flags & ParallelRasterizer.CLIPPED) != 0;
        jagged = (flags & ParallelRasterizer.JAGGED) != 0;
        lowMemory = (flags & ParallelRasterizer.LOW_MEMORY) != 0;
        aBoolean1529 = (flags & ParallelRasterizer.OPAQUE_TEXTURE) != 0;
        anInt1531 = alpha;
    }

    /**
     * Evaluates whether the long edge ({@code y0 -> y2}) sits on the left side of the triangle,
     * preserving the exact branch order and slope tie-breaking of {@link ThreeDimensionalCanvas}.
     */
    private static boolean isLongEdgeOnLeft(int y0, int y1, int dxLong, int dxTop, int dxBot,
                                            boolean odd, boolean checkFlatTop) {
        if (!odd) {
            return checkFlatTop
                    ? (y0 != y1 && dxLong < dxTop || y0 == y1 && dxLong > dxBot)
                    : (dxLong < dxTop);
        }
        return checkFlatTop
                ? !(y0 != y1 && dxTop < dxLong || y0 == y1 && dxBot > dxLong)
                : !(dxTop < dxLong);
    }

    void gouraudTriangle(int[] pixels, int minY, int maxY, int yA, int yB, int yC,
                         int xA, int xB, int xC, int cA, int cB, int cC) {
        int dxAB = 0;
        int dcAB = 0;
        if (yB != yA) {
            dxAB = (xB - xA << 16) / (yB - yA);
            dcAB = (cB - cA << 15) / (yB - yA);
        }
        int dxBC = 0;
        int dcBC = 0;
        if (yC != yB) {
            dxBC = (xC - xB << 16) / (yC - yB);
            dcBC = (cC - cB << 15) / (yC - yB);
        }
        int dxCA = 0;
        int dcCA = 0;
        if (yC != yA) {
            dxCA = (xA - xC << 16) / (yA - yC);
            dcCA = (cA - cC << 15) / (yA - yC);
        }
        if (yA <= yB && yA <= yC) {
            if (yB < yC) {
                scanGouraud(pixels, minY, maxY, yA, yB, yC, xA, xB, cA, cB,
                        dxCA, dcCA, dxAB, dcAB, dxBC, dcBC, false, true);
            } else {
                scanGouraud(pixels, minY, maxY, yA, yC, yB, xA, xC, cA, cC,
                        dxAB, dcAB, dxCA, dcCA, dxBC, dcBC, true, true);
            }
        } else if (yB <= yC) {
            if (yC < yA) {
                scanGouraud(pixels, minY, maxY, yB, yC, yA, xB, xC, cB, cC,
                        dxAB, dcAB, dxBC, dcBC, dxCA, dcCA, false, true);
            } else {
                scanGouraud(pixels, minY, maxY, yB, yA, yC, xB, xA, cB, cA,
                        dxBC, dcBC, dxAB, dcAB, dxCA, dcCA, true, false);
            }
        } else if (yA < yB) {
            scanGouraud(pixels, minY, maxY, yC, yA, yB, xC, xA, cC, cA,
                    dxBC, dcBC, dxCA, dcCA, dxAB, dcAB, false, false);
        } else {
            scanGouraud(pixels, minY, maxY, yC, yB, yA, xC, xB, cC, cB,
                    dxCA, dcCA, dxBC, dcBC, dxAB, dcAB, true, false);
        }
    }

    private void scanGouraud(int[] pixels, int minY, int maxY, int y0, int y1, int y2,
                             int x0, int x1, int c0, int c1,
                             int dxLong, int dcLong, int dxTop, int dcTop, int dxBot, int dcBot,
                             boolean odd, boolean checkFlatTop) {
        if (y0 >= maxY || y0 >= endY) return;
        if (y1 > endY) y1 = endY;
        if (y2 > endY) y2 = endY;
        if (y2 <= minY) return;

        int xLong = x0 << 16;
        int xTop = xLong;
        int cLong = c0 << 15;
        int cTop = cLong;
        if (y0 < 0) {
            xLong -= dxLong * y0;
            xTop -= dxTop * y0;
            cLong -= dcLong * y0;
            cTop -= dcTop * y0;
            y0 = 0;
        }
        int xBot = x1 << 16;
        int cBot = c1 << 15;
        if (y1 < 0) {
            xBot -= dxBot * y1;
            cBot -= dcBot * y1;
            y1 = 0;
        }
        boolean longOnLeft = isLongEdgeOnLeft(y0, y1, dxLong, dxTop, dxBot, odd, checkFlatTop);
        if (y2 > maxY) y2 = maxY;
        if (y1 > maxY) y1 = maxY;
        if (y0 < minY) {
            int skip = minY - y0;
            xLong += dxLong * skip;
            xTop += dxTop * skip;
            cLong += dcLong * skip;
            cTop += dcTop * skip;
            y0 = minY;
        }
        if (y1 < minY) {
            int skip = minY - y1;
            xBot += dxBot * skip;
            cBot += dcBot * skip;
            y1 = minY;
        }
        int botRows = y2 - y1;
        int topRows = y1 - y0;
        int rowBase = lineOffsets[y0];
        if (longOnLeft) {
            for (; --topRows >= 0; rowBase += width) {
                gouraudRaster(pixels, rowBase, 0, 0, xLong >> 16, xTop >> 16, cLong >> 7, cTop >> 7);
                xLong += dxLong;
                xTop += dxTop;
                cLong += dcLong;
                cTop += dcTop;
            }
            while (--botRows >= 0) {
                gouraudRaster(pixels, rowBase, 0, 0, xLong >> 16, xBot >> 16, cLong >> 7, cBot >> 7);
                xLong += dxLong;
                xBot += dxBot;
                cLong += dcLong;
                cBot += dcBot;
                rowBase += width;
            }
        } else {
            for (; --topRows >= 0; rowBase += width) {
                gouraudRaster(pixels, rowBase, 0, 0, xTop >> 16, xLong >> 16, cTop >> 7, cLong >> 7);
                xLong += dxLong;
                xTop += dxTop;
                cLong += dcLong;
                cTop += dcTop;
            }
            while (--botRows >= 0) {
                gouraudRaster(pixels, rowBase, 0, 0, xBot >> 16, xLong >> 16, cBot >> 7, cLong >> 7);
                xLong += dxLong;
                xBot += dxBot;
                cLong += dcLong;
                cBot += dcBot;
                rowBase += width;
            }
        }
    }

    void flatTriangle(int[] pixels, int minY, int maxY, int yA, int yB, int yC,
                      int xA, int xB, int xC, int color) {
        int dxAB = yB != yA ? (xB - xA << 16) / (yB - yA) : 0;
        int dxBC = yC != yB ? (xC - xB << 16) / (yC - yB) : 0;
        int dxCA = yC != yA ? (xA - xC << 16) / (yA - yC) : 0;
        if (yA <= yB && yA <= yC) {
            if (yB < yC) {
                scanFlat(pixels, minY, maxY, yA, yB, yC, xA, xB, color, dxCA, dxAB, dxBC, false, true);
            } else {
                scanFlat(pixels, minY, maxY, yA, yC, yB, xA, xC, color, dxAB, dxCA, dxBC, true, true);
            }
        } else if (yB <= yC) {
            if (yC < yA) {
                scanFlat(pixels, minY, maxY, yB, yC, yA, xB, xC, color, dxAB, dxBC, dxCA, false, true);
            } else {
                scanFlat(pixels, minY, maxY, yB, yA, yC, xB, xA, color, dxBC, dxAB, dxCA, true, false);
            }
        } else if (yA < yB) {
            scanFlat(pixels, minY, maxY, yC, yA, yB, xC, xA, color, dxBC, dxCA, dxAB, false, false);
        } else {
            scanFlat(pixels, minY, maxY, yC, yB, yA, xC, xB, color, dxCA, dxBC, dxAB, true, false);
        }
    }

    private void scanFlat(int[] pixels, int minY, int maxY, int y0, int y1, int y2,
                          int x0, int x1, int color, int dxLong, int dxTop, int dxBot,
                          boolean odd, boolean checkFlatTop) {
        if (y0 >= maxY || y0 >= endY) return;
        if (y1 > endY) y1 = endY;
        if (y2 > endY) y2 = endY;
        if (y2 <= minY) return;

        int xLong = x0 << 16;
        int xTop = xLong;
        if (y0 < 0) {
            xLong -= dxLong * y0;
            xTop -= dxTop * y0;
            y0 = 0;
        }
        int xBot = x1 << 16;
        if (y1 < 0) {
            xBot -= dxBot * y1;
            y1 = 0;
        }
        boolean longOnLeft = isLongEdgeOnLeft(y0, y1, dxLong, dxTop, dxBot, odd, checkFlatTop);
        if (y2 > maxY) y2 = maxY;
        if (y1 > maxY) y1 = maxY;
        if (y0 < minY) {
            int skip = minY - y0;
            xLong += dxLong * skip;
            xTop += dxTop * skip;
            y0 = minY;
        }
        if (y1 < minY) {
            xBot += dxBot * (minY - y1);
            y1 = minY;
        }
        int botRows = y2 - y1;
        int topRows = y1 - y0;
        int rowBase = lineOffsets[y0];
        if (longOnLeft) {
            for (; --topRows >= 0; rowBase += width) {
                flatRaster(pixels, rowBase, color, 0, xLong >> 16, xTop >> 16);
                xLong += dxLong;
                xTop += dxTop;
            }
            while (--botRows >= 0) {
                flatRaster(pixels, rowBase, color, 0, xLong >> 16, xBot >> 16);
                xLong += dxLong;
                xBot += dxBot;
                rowBase += width;
            }
        } else {
            for (; --topRows >= 0; rowBase += width) {
                flatRaster(pixels, rowBase, color, 0, xTop >> 16, xLong >> 16);
                xLong += dxLong;
                xTop += dxTop;
            }
            while (--botRows >= 0) {
                flatRaster(pixels, rowBase, color, 0, xBot >> 16, xLong >> 16);
                xLong += dxLong;
                xBot += dxBot;
                rowBase += width;
            }
        }
    }

    void textureTriangle(int[] pixels, int[] texels, int minY, int maxY,
                         int yA, int yB, int yC, int xA, int xB, int xC,
                         int cA, int cB, int cC,
                         int txO, int txM, int txN, int tyO, int tyM, int tyN,
                         int tzO, int tzM, int tzN) {
        int dxM = txO - txM;
        int dyM = tyO - tyM;
        int dzM = tzO - tzM;
        int dxN = txN - txO;
        int dyN = tyN - tyO;
        int dzN = tzN - tzO;
        int u0 = dxN * tyO - dyN * txO << 14;
        int dux = dyN * tzO - dzN * tyO << 8;
        int duy = dzN * txO - dxN * tzO << 5;
        int v0 = dxM * tyO - dyM * txO << 14;
        int dvx = dyM * tzO - dzM * tyO << 8;
        int dvy = dzM * txO - dxM * tzO << 5;
        int w0 = dyM * dxN - dxM * dyN << 14;
        int dwx = dzM * dyN - dyM * dzN << 8;
        int dwy = dxM * dzN - dzM * dxN << 5;

        int dxAB = 0;
        int dcAB = 0;
        if (yB != yA) {
            dxAB = (xB - xA << 16) / (yB - yA);
            dcAB = (cB - cA << 16) / (yB - yA);
        }
        int dxBC = 0;
        int dcBC = 0;
        if (yC != yB) {
            dxBC = (xC - xB << 16) / (yC - yB);
            dcBC = (cC - cB << 16) / (yC - yB);
        }
        int dxCA = 0;
        int dcCA = 0;
        if (yC != yA) {
            dxCA = (xA - xC << 16) / (yA - yC);
            dcCA = (cA - cC << 16) / (yA - yC);
        }
        if (yA <= yB && yA <= yC) {
            if (yB < yC) {
                scanTexture(pixels, texels, minY, maxY, yA, yB, yC, xA, xB, cA, cB,
                        dxCA, dcCA, dxAB, dcAB, dxBC, dcBC,
                        u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, false, true);
            } else {
                scanTexture(pixels, texels, minY, maxY, yA, yC, yB, xA, xC, cA, cC,
                        dxAB, dcAB, dxCA, dcCA, dxBC, dcBC,
                        u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, true, true);
            }
        } else if (yB <= yC) {
            if (yC < yA) {
                scanTexture(pixels, texels, minY, maxY, yB, yC, yA, xB, xC, cB, cC,
                        dxAB, dcAB, dxBC, dcBC, dxCA, dcCA,
                        u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, false, true);
            } else {
                scanTexture(pixels, texels, minY, maxY, yB, yA, yC, xB, xA, cB, cA,
                        dxBC, dcBC, dxAB, dcAB, dxCA, dcCA,
                        u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, true, false);
            }
        } else if (yA < yB) {
            scanTexture(pixels, texels, minY, maxY, yC, yA, yB, xC, xA, cC, cA,
                    dxBC, dcBC, dxCA, dcCA, dxAB, dcAB,
                    u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, false, false);
        } else {
            scanTexture(pixels, texels, minY, maxY, yC, yB, yA, xC, xB, cC, cB,
                    dxCA, dcCA, dxBC, dcBC, dxAB, dcAB,
                    u0, dux, duy, v0, dvx, dvy, w0, dwx, dwy, true, false);
        }
    }

    private void scanTexture(int[] pixels, int[] texels, int minY, int maxY, int y0, int y1, int y2,
                             int x0, int x1, int c0, int c1,
                             int dxLong, int dcLong, int dxTop, int dcTop, int dxBot, int dcBot,
                             int u, int dux, int duy, int v, int dvx, int dvy, int w, int dwx, int dwy,
                             boolean odd, boolean checkFlatTop) {
        if (y0 >= maxY || y0 >= endY) return;
        if (y1 > endY) y1 = endY;
        if (y2 > endY) y2 = endY;
        if (y2 <= minY) return;

        int xLong = x0 << 16;
        int xTop = xLong;
        int cLong = c0 << 16;
        int cTop = cLong;
        if (y0 < 0) {
            xLong -= dxLong * y0;
            xTop -= dxTop * y0;
            cLong -= dcLong * y0;
            cTop -= dcTop * y0;
            y0 = 0;
        }
        int xBot = x1 << 16;
        int cBot = c1 << 16;
        if (y1 < 0) {
            xBot -= dxBot * y1;
            cBot -= dcBot * y1;
            y1 = 0;
        }
        boolean longOnLeft = isLongEdgeOnLeft(y0, y1, dxLong, dxTop, dxBot, odd, checkFlatTop);
        if (y2 > maxY) y2 = maxY;
        if (y1 > maxY) y1 = maxY;
        if (y0 < minY) {
            int skip = minY - y0;
            xLong += dxLong * skip;
            xTop += dxTop * skip;
            cLong += dcLong * skip;
            cTop += dcTop * skip;
            y0 = minY;
        }
        if (y1 < minY) {
            int skip = minY - y1;
            xBot += dxBot * skip;
            cBot += dcBot * skip;
            y1 = minY;
        }
        int dy = y0 - halfParentHeight;
        u += duy * dy;
        v += dvy * dy;
        w += dwy * dy;
        int botRows = y2 - y1;
        int topRows = y1 - y0;
        int rowBase = lineOffsets[y0];
        if (longOnLeft) {
            while (--topRows >= 0) {
                textureRaster(pixels, texels, 0, 0, rowBase, xLong >> 16, xTop >> 16,
                        cLong >> 8, cTop >> 8, u, v, w, dux, dvx, dwx);
                xLong += dxLong;
                xTop += dxTop;
                cLong += dcLong;
                cTop += dcTop;
                rowBase += width;
                u += duy;
                v += dvy;
                w += dwy;
            }
            while (--botRows >= 0) {
                textureRaster(pixels, texels, 0, 0, rowBase, xLong >> 16, xBot >> 16,
                        cLong >> 8, cBot >> 8, u, v, w, dux, dvx, dwx);
                xLong += dxLong;
                xBot += dxBot;
                cLong += dcLong;
                cBot += dcBot;
                rowBase += width;
                u += duy;
                v += dvy;
                w += dwy;
            }
        } else {
            while (--topRows >= 0) {
                textureRaster(pixels, texels, 0, 0, rowBase, xTop >> 16, xLong >> 16,
                        cTop >> 8, cLong >> 8, u, v, w, dux, dvx, dwx);
                xLong += dxLong;
                xTop += dxTop;
                cLong += dcLong;
                cTop += dcTop;
                rowBase += width;
                u += duy;
                v += dvy;
                w += dwy;
            }
            while (--botRows >= 0) {
                textureRaster(pixels, texels, 0, 0, rowBase, xBot >> 16, xLong >> 16,
                        cBot >> 8, cLong >> 8, u, v, w, dux, dvx, dwx);
                xLong += dxLong;
                xBot += dxBot;
                cLong += dcLong;
                cBot += dcBot;
                rowBase += width;
                u += duy;
                v += dvy;
                w += dwy;
            }
        }
    }
    void gouraudRaster(int ai[], int i, int j, int k, int l, int i1, int j1, int k1) {
		if (jagged) {
			int l1;
			if (hClip) {
				if (i1 - l > 3)
					l1 = (k1 - j1) / (i1 - l);
				else
					l1 = 0;
				if (i1 > lastPixelX)
					i1 = lastPixelX;
				if (l < 0) {
					j1 -= l * l1;
					l = 0;
				}
				if (l >= i1)
					return;
				i += l;
				k = i1 - l >> 2;
				l1 <<= 2;
			} else {
				if (l >= i1)
					return;
				i += l;
				k = i1 - l >> 2;
				if (k > 0)
					l1 = (k1 - j1) * ThreeDimensionalCanvas.rasterReciprocal(divTable, k) >> 15;
				else
					l1 = 0;
			}
			if (anInt1531 == 0) {
				while (--k >= 0) {
					j = anIntArray1548[j1 >> 8];
					j1 += l1;
					ai[i++] = j;
					ai[i++] = j;
					ai[i++] = j;
					ai[i++] = j;
				}
				k = i1 - l & 3;
				if (k > 0) {
					j = anIntArray1548[j1 >> 8];
					do
						ai[i++] = j;
					while (--k > 0);
					return;
				}
			} else {
				int j2 = anInt1531;
				int l2 = 256 - anInt1531;
				while (--k >= 0) {
					j = anIntArray1548[j1 >> 8];
					j1 += l1;
					j = ((j & 0xff00ff) * l2 >> 8 & 0xff00ff) + ((j & 0xff00) * l2 >> 8 & 0xff00);
					ai[i++] = j + ((ai[i] & 0xff00ff) * j2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j2 >> 8 & 0xff00);
					ai[i++] = j + ((ai[i] & 0xff00ff) * j2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j2 >> 8 & 0xff00);
					ai[i++] = j + ((ai[i] & 0xff00ff) * j2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j2 >> 8 & 0xff00);
					ai[i++] = j + ((ai[i] & 0xff00ff) * j2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j2 >> 8 & 0xff00);
				}
				k = i1 - l & 3;
				if (k > 0) {
					j = anIntArray1548[j1 >> 8];
					j = ((j & 0xff00ff) * l2 >> 8 & 0xff00ff) + ((j & 0xff00) * l2 >> 8 & 0xff00);
					do
						ai[i++] = j + ((ai[i] & 0xff00ff) * j2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j2 >> 8 & 0xff00);
					while (--k > 0);
				}
			}
			return;
		}
		if (l >= i1) {
            return;
        }
		int i2 = (k1 - j1) / (i1 - l);
		if (hClip) {
			if (i1 > lastPixelX)
				i1 = lastPixelX;
			if (l < 0) {
				j1 -= l * i2;
				l = 0;
			}
			if (l >= i1)
				return;
		}
		i += l;
		k = i1 - l;
		if (anInt1531 == 0) {
			do {
				ai[i++] = anIntArray1548[j1 >> 8];
				j1 += i2;
			} while (--k > 0);
			return;
		}
		int k2 = anInt1531;
		int i3 = 256 - anInt1531;
		do {
			j = anIntArray1548[j1 >> 8];
			j1 += i2;
			j = ((j & 0xff00ff) * i3 >> 8 & 0xff00ff) + ((j & 0xff00) * i3 >> 8 & 0xff00);
			ai[i++] = j + ((ai[i] & 0xff00ff) * k2 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * k2 >> 8 & 0xff00);
		} while (--k > 0);
	}

    void flatRaster(int ai[], int i, int j, int k, int l, int i1) {
		if (hClip) {
			if (i1 > lastPixelX)
				i1 = lastPixelX;
			if (l < 0)
				l = 0;
		}
		if (l >= i1)
			return;
		i += l;
		k = i1 - l >> 2;
		if (anInt1531 == 0) {
			while (--k >= 0) {
				ai[i++] = j;
				ai[i++] = j;
				ai[i++] = j;
				ai[i++] = j;
			}
			for (k = i1 - l & 3; --k >= 0;)
				ai[i++] = j;

			return;
		}
		int j1 = anInt1531;
		int k1 = 256 - anInt1531;
		j = ((j & 0xff00ff) * k1 >> 8 & 0xff00ff) + ((j & 0xff00) * k1 >> 8 & 0xff00);
		while (--k >= 0) {
			ai[i++] = j + ((ai[i] & 0xff00ff) * j1 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j1 >> 8 & 0xff00);
			ai[i++] = j + ((ai[i] & 0xff00ff) * j1 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j1 >> 8 & 0xff00);
			ai[i++] = j + ((ai[i] & 0xff00ff) * j1 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j1 >> 8 & 0xff00);
			ai[i++] = j + ((ai[i] & 0xff00ff) * j1 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j1 >> 8 & 0xff00);
		}
		for (k = i1 - l & 3; --k >= 0;)
			ai[i++] = j + ((ai[i] & 0xff00ff) * j1 >> 8 & 0xff00ff) + ((ai[i] & 0xff00) * j1 >> 8 & 0xff00);

	}

    void textureRaster(int ai[], int ai1[], int i, int j, int k, int l, int i1, int j1, int k1, int l1,
									 int i2, int j2, int k2, int l2, int i3) {
		if (l >= i1) {
            return;
        }
		int j3;
		int k3;
		if (hClip) {
			j3 = (k1 - j1) / (i1 - l);
			if (i1 > lastPixelX) {
                i1 = lastPixelX;
            }
			if (l < 0) {
				j1 -= l * j3;
				l = 0;
			}
			if (l >= i1) {
                return;
            }
			k3 = i1 - l >> 3;
			j3 <<= 12;
			j1 <<= 9;
		} else {
			if (i1 - l > 7) {
				k3 = i1 - l >> 3;
				j3 = (k1 - j1) * ThreeDimensionalCanvas.rasterReciprocal(divTable, k3) >> 6;
			} else {
				k3 = 0;
				j3 = 0;
			}
			j1 <<= 9;
		}
		k += l;
		if (lowMemory) {
			int i4 = 0;
			int k4 = 0;
			int k6 = l - halfParentWidth;
			l1 += (k2 >> 3) * k6;
			i2 += (l2 >> 3) * k6;
			j2 += (i3 >> 3) * k6;
			int i5 = j2 >> 12;
			if (i5 != 0) {
				i = l1 / i5;
				j = i2 / i5;
				if (i < 0)
					i = 0;
				else if (i > 4032)
					i = 4032;
			}
			l1 += k2;
			i2 += l2;
			j2 += i3;
			i5 = j2 >> 12;
			if (i5 != 0) {
				i4 = l1 / i5;
				k4 = i2 / i5;
				if (i4 < 7)
					i4 = 7;
				else if (i4 > 4032)
					i4 = 4032;
			}
			int i7 = i4 - i >> 3;
			int k7 = k4 - j >> 3;
			i += (j1 & 0x600000) >> 3;
			int i8 = j1 >> 23;
			if (aBoolean1529) {
				while (k3-- > 0) {
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i = i4;
					j = k4;
					l1 += k2;
					i2 += l2;
					j2 += i3;
					int j5 = j2 >> 12;
					if (j5 != 0) {
						i4 = l1 / j5;
						k4 = i2 / j5;
						if (i4 < 7)
							i4 = 7;
						else if (i4 > 4032)
							i4 = 4032;
					}
					i7 = i4 - i >> 3;
					k7 = k4 - j >> 3;
					j1 += j3;
					i += (j1 & 0x600000) >> 3;
					i8 = j1 >> 23;
				}
				for (k3 = i1 - l & 7; k3-- > 0;) {
					ai[k++] = ai1[(j & 0xfc0) + (i >> 6)] >>> i8;
					i += i7;
					j += k7;
				}

				return;
			}
			while (k3-- > 0) {
				int k8;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i += i7;
				j += k7;
				if ((k8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = k8;
				k++;
				i = i4;
				j = k4;
				l1 += k2;
				i2 += l2;
				j2 += i3;
				int k5 = j2 >> 12;
				if (k5 != 0) {
					i4 = l1 / k5;
					k4 = i2 / k5;
					if (i4 < 7)
						i4 = 7;
					else if (i4 > 4032)
						i4 = 4032;
				}
				i7 = i4 - i >> 3;
				k7 = k4 - j >> 3;
				j1 += j3;
				i += (j1 & 0x600000) >> 3;
				i8 = j1 >> 23;
			}
			for (k3 = i1 - l & 7; k3-- > 0;) {
				int l8;
				if ((l8 = ai1[(j & 0xfc0) + (i >> 6)] >>> i8) != 0)
					ai[k] = l8;
				k++;
				i += i7;
				j += k7;
			}

			return;
		}
		int j4 = 0;
		int l4 = 0;
		int l6 = l - halfParentWidth;
		l1 += (k2 >> 3) * l6;
		i2 += (l2 >> 3) * l6;
		j2 += (i3 >> 3) * l6;
		int l5 = j2 >> 14;
		if (l5 != 0) {
			i = l1 / l5;
			j = i2 / l5;
			if (i < 0)
				i = 0;
			else if (i > 16256)
				i = 16256;
		}
		l1 += k2;
		i2 += l2;
		j2 += i3;
		l5 = j2 >> 14;
		if (l5 != 0) {
			j4 = l1 / l5;
			l4 = i2 / l5;
			if (j4 < 7)
				j4 = 7;
			else if (j4 > 16256)
				j4 = 16256;
		}
		int j7 = j4 - i >> 3;
		int l7 = l4 - j >> 3;
		i += j1 & 0x600000;
		int j8 = j1 >> 23;
		if (aBoolean1529) {
			while (k3-- > 0) {
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i = j4;
				j = l4;
				l1 += k2;
				i2 += l2;
				j2 += i3;
				int i6 = j2 >> 14;
				if (i6 != 0) {
					j4 = l1 / i6;
					l4 = i2 / i6;
					if (j4 < 7)
						j4 = 7;
					else if (j4 > 16256)
						j4 = 16256;
				}
				j7 = j4 - i >> 3;
				l7 = l4 - j >> 3;
				j1 += j3;
				i += j1 & 0x600000;
				j8 = j1 >> 23;
			}
			for (k3 = i1 - l & 7; k3-- > 0;) {
				ai[k++] = ai1[(j & 0x3f80) + (i >> 7)] >>> j8;
				i += j7;
				j += l7;
			}

			return;
		}
		while (k3-- > 0) {
			int i9;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i += j7;
			j += l7;
			if ((i9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = i9;
			k++;
			i = j4;
			j = l4;
			l1 += k2;
			i2 += l2;
			j2 += i3;
			int j6 = j2 >> 14;
			if (j6 != 0) {
				j4 = l1 / j6;
				l4 = i2 / j6;
				if (j4 < 7)
					j4 = 7;
				else if (j4 > 16256)
					j4 = 16256;
			}
			j7 = j4 - i >> 3;
			l7 = l4 - j >> 3;
			j1 += j3;
			i += j1 & 0x600000;
			j8 = j1 >> 23;
		}
		for (int l3 = i1 - l & 7; l3-- > 0;) {
			int j9;
			if ((j9 = ai1[(j & 0x3f80) + (i >> 7)] >>> j8) != 0)
				ai[k] = j9;
			k++;
			i += j7;
			j += l7;
		}

	}
}
