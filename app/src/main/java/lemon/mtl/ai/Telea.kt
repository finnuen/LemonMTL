package lemon.mtl.ai

import java.util.PriorityQueue

/*
 * Telea's inpainting by fast marching, ported from OpenCV 4.13.0's
 * `cv::inpaint` with `INPAINT_TELEA` on 8-bit, 3-channel images:
 * https://github.com/opencv/opencv/blob/fe38fc608f6acb8b68953438a62305d8318f4fcd/modules/photo/src/inpaint.cpp
 *
 * It keeps OpenCV's arithmetic, its queue's order, and its quirks, such as the
 * image gradient's doubled central difference and its row offset, so it gives
 * OpenCV's result on the same input. The flags and arrival times carry
 * OpenCV's one-pixel border, and the image is read one pixel in from them.
 *
 * The file it is ported from carries this notice, which its license asks a
 * redistribution of its source to keep:
 *
 *                        Intel License Agreement
 *                For Open Source Computer Vision Library
 *
 * Copyright (C) 2000, Intel Corporation, all rights reserved.
 * Third party copyrights are property of their respective icvers.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 *   * Redistribution's of source code must retain the above copyright notice,
 *     this list of conditions and the following disclaimer.
 *
 *   * Redistribution's in binary form must reproduce the above copyright
 *     notice, this list of conditions and the following disclaimer in the
 *     documentation and/or other materials provided with the distribution.
 *
 *   * The name of Intel Corporation may not be used to endorse or promote
 *     products derived from this software without specific prior written
 *     permission.
 *
 * This software is provided by the copyright holders and contributors "as is"
 * and any express or implied warranties, including, but not limited to, the
 * implied warranties of merchantability and fitness for a particular purpose
 * are disclaimed. In no event shall the Intel Corporation or contributors be
 * liable for any direct, indirect, incidental, special, exemplary, or
 * consequential damages (including, but not limited to, procurement of
 * substitute goods or services; loss of use, data, or profits; or business
 * interruption) however caused and on any theory of liability, whether in
 * contract, strict liability, or tort (including negligence or otherwise)
 * arising in any way out of the use of this software, even if advised of the
 * possibility of such damage.
 */

/**
 * Telea's fast-marching fill, for the smooth backgrounds the fill tiers leave
 * to a model otherwise. The window is a cropped page: [pixels] is ARGB, and a
 * true [holes] pixel is rebuilt from the known pixels within [radius].
 */
object Telea {

    /** Known outside the narrow band. */
    private const val KNOWN = 0

    /** The narrow band, known. */
    private const val BAND = 1

    /** Unknown. */
    private const val INSIDE = 2

    /** Known, marked while the outer distances are computed. */
    private const val CHANGE = 3

    fun inpaint(
        pixels: IntArray,
        width: Int,
        height: Int,
        holes: BooleanArray,
        radius: Int,
    ): IntArray {
        require(pixels.size == width * height)
        require(holes.size == width * height)
        val range = radius.coerceIn(1, 100)
        val cols = width
        val rows = height
        val grid = Grid(rows + 2, cols + 2)

        // COPY_MASK_BORDER1_C1 then SET_BORDER1_C1(mask, 0).
        val unknown = ByteArray(grid.len)
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (holes[y * width + x]) unknown[grid.at(y + 1, x + 1)] = INSIDE.toByte()
            }
        }
        grid.setBorder(unknown, 0)

        val flags = ByteArray(grid.len)
        val times = FloatArray(grid.len) { 1.0e6f }
        var band = grid.subtract(grid.dilateCross(unknown), unknown)
        grid.setBorder(band, 0)
        val heap = Queue()
        heap.add(band, grid.cols)
        for (index in 0 until grid.len) {
            if (band[index].toInt() != 0) {
                flags[index] = BAND.toByte()
                times[index] = 0f
            }
            if (unknown[index].toInt() != 0) flags[index] = INSIDE.toByte()
        }

        // The arrival times outside the band, within `range`, negated.
        var outside = grid.subtract(grid.dilateSquare(unknown, range), unknown)
        val outer = Queue()
        outer.add(band, grid.cols)
        outside = grid.subtract(outside, band)
        grid.setBorder(outside, 0)
        grid.march(outside, times, outer, true)

        val output = pixels.copyOf()
        grid.fill(flags, times, output, range, heap)
        return output
    }

    /** A queue entry: its arrival time and insertion order, CvHeapElem. */
    private data class Element(
        val time: Float,
        val i: Int,
        val j: Int,
        val order: Long,
    )

    /** CvPriorityQueueFloat: earliest time first, then first pushed. */
    private class Queue {
        private val heap = PriorityQueue(
            compareBy<Element> { it.time }.thenBy { it.order },
        )
        private var next = 0L

        /** Every nonzero pixel, in raster order, at time 0. */
        fun add(pixels: ByteArray, cols: Int) {
            for (index in pixels.indices) {
                if (pixels[index].toInt() != 0) push(index / cols, index % cols, 0f)
            }
        }

        fun push(i: Int, j: Int, time: Float) {
            heap.add(Element(time, i, j, next++))
        }

        fun pop(): Element? = heap.poll()
    }

    /** The bordered grid's dimensions. */
    private class Grid(val rows: Int, val cols: Int) {
        val len: Int get() = rows * cols

        fun at(i: Int, j: Int): Int = i * cols + j

        /** SET_BORDER1_C1. */
        fun setBorder(pixels: ByteArray, value: Int) {
            for (j in 0 until cols) {
                pixels[at(0, j)] = value.toByte()
                pixels[at(rows - 1, j)] = value.toByte()
            }
            for (i in 1 until rows - 1) {
                pixels[at(i, 0)] = value.toByte()
                pixels[at(i, cols - 1)] = value.toByte()
            }
        }

        /** cv::dilate with a 3x3 cross: what lies outside adds nothing. */
        fun dilateCross(pixels: ByteArray): ByteArray {
            val output = pixels.copyOf()
            for (i in 0 until rows) {
                for (j in 0 until cols) {
                    var value = pixels[at(i, j)].toInt()
                    if (i > 0) value = maxOf(value, pixels[at(i - 1, j)].toInt())
                    if (i + 1 < rows) value = maxOf(value, pixels[at(i + 1, j)].toInt())
                    if (j > 0) value = maxOf(value, pixels[at(i, j - 1)].toInt())
                    if (j + 1 < cols) value = maxOf(value, pixels[at(i, j + 1)].toInt())
                    output[at(i, j)] = value.toByte()
                }
            }
            return output
        }

        /** cv::dilate with a square 2 * range + 1 a side, separably. */
        fun dilateSquare(pixels: ByteArray, range: Int): ByteArray {
            val rowMax = ByteArray(len)
            for (i in 0 until rows) {
                for (j in 0 until cols) {
                    val low = (j - range).coerceAtLeast(0)
                    val high = (j + range).coerceAtMost(cols - 1)
                    var value = 0
                    for (l in low..high) value = maxOf(value, pixels[at(i, l)].toInt())
                    rowMax[at(i, j)] = value.toByte()
                }
            }
            val output = ByteArray(len)
            for (i in 0 until rows) {
                for (j in 0 until cols) {
                    val low = (i - range).coerceAtLeast(0)
                    val high = (i + range).coerceAtMost(rows - 1)
                    var value = 0
                    for (k in low..high) value = maxOf(value, rowMax[at(k, j)].toInt())
                    output[at(i, j)] = value.toByte()
                }
            }
            return output
        }

        fun subtract(a: ByteArray, b: ByteArray): ByteArray =
            ByteArray(a.size) { index ->
                (a[index].toInt() - b[index].toInt()).coerceAtLeast(0).toByte()
            }

        /** FastMarching_solve. */
        fun solve(
            i1: Int,
            j1: Int,
            i2: Int,
            j2: Int,
            flags: ByteArray,
            times: FloatArray,
        ): Float {
            val a11 = times[at(i1, j1)].toDouble()
            val a22 = times[at(i2, j2)].toDouble()
            val m12 = minOf(a11, a22)
            val solution = if (flags[at(i1, j1)].toInt() != INSIDE) {
                if (flags[at(i2, j2)].toInt() != INSIDE) {
                    if (kotlin.math.abs(a11 - a22) >= 1.0) {
                        1.0 + m12
                    } else {
                        (a11 + a22 + kotlin.math.sqrt(2.0 - (a11 - a22) * (a11 - a22))) * 0.5
                    }
                } else {
                    1.0 + a11
                }
            } else if (flags[at(i2, j2)].toInt() != INSIDE) {
                1.0 + a22
            } else {
                1.0 + m12
            }
            return solution.toFloat()
        }

        /** min4 of the four quadrants' solutions at (i, j). */
        fun arrival(i: Int, j: Int, flags: ByteArray, times: FloatArray): Float {
            val a = solve(i - 1, j, i, j - 1, flags, times)
            val b = solve(i + 1, j, i, j - 1, flags, times)
            val c = solve(i - 1, j, i, j + 1, flags, times)
            val d = solve(i + 1, j, i, j + 1, flags, times)
            return minOf(minOf(a, b), minOf(c, d))
        }

        /** The 4-neighbour q of (ii, jj), in OpenCV's order: up, left, down, right. */
        fun neighbour(ii: Int, jj: Int, q: Int): Pair<Int, Int> = when (q) {
            0 -> (ii - 1) to jj
            1 -> ii to (jj - 1)
            2 -> (ii + 1) to jj
            else -> ii to (jj + 1)
        }

        /** icvCalcFMM. */
        fun march(flags: ByteArray, times: FloatArray, heap: Queue) {
            march(flags, times, heap, false)
        }

        fun march(flags: ByteArray, times: FloatArray, heap: Queue, negate: Boolean) {
            val known = if (negate) CHANGE else KNOWN
            while (true) {
                val element = heap.pop() ?: break
                val (ii, jj) = element.i to element.j
                flags[at(ii, jj)] = known.toByte()
                for (q in 0..3) {
                    val (i, j) = neighbour(ii, jj, q)
                    // OpenCV's bounds, which let the last row and column through.
                    if (i <= 0 || j <= 0 || i > rows || j > cols) continue
                    if (flags[at(i, j)].toInt() == INSIDE) {
                        val time = arrival(i, j, flags, times)
                        times[at(i, j)] = time
                        flags[at(i, j)] = BAND.toByte()
                        heap.push(i, j, time)
                    }
                }
            }
            if (negate) {
                for (index in 0 until len) {
                    if (flags[index].toInt() == CHANGE) {
                        flags[index] = KNOWN.toByte()
                        times[index] = -times[index]
                    }
                }
            }
        }

        /** icvTeleaInpaintFMM, three-channel. */
        fun fill(
            flags: ByteArray,
            times: FloatArray,
            output: IntArray,
            range: Int,
            heap: Queue,
        ) {
            val imageWidth = cols - 2
            val imageHeight = rows - 2
            fun pixel(row: Int, col: Int, color: Int): Float {
                val value = output[row * imageWidth + col]
                val channel = when (color) {
                    0 -> (value ushr 16) and 0xFF
                    1 -> (value ushr 8) and 0xFF
                    else -> value and 0xFF
                }
                return channel.toFloat()
            }
            fun integer(row: Int, col: Int, color: Int): Int {
                val value = output[row * imageWidth + col]
                return when (color) {
                    0 -> (value ushr 16) and 0xFF
                    1 -> (value ushr 8) and 0xFF
                    else -> value and 0xFF
                }
            }
            while (true) {
                val element = heap.pop() ?: break
                val (ii, jj) = element.i to element.j
                flags[at(ii, jj)] = KNOWN.toByte()
                for (q in 0..3) {
                    val (i, j) = neighbour(ii, jj, q)
                    if (i <= 0 || j <= 0 || i > rows - 1 || j > cols - 1) continue
                    if (flags[at(i, j)].toInt() != INSIDE) continue
                    val time = arrival(i, j, flags, times)
                    times[at(i, j)] = time

                    fun notInside(pi: Int, pj: Int): Boolean =
                        flags[at(pi, pj)].toInt() != INSIDE

                    fun t(pi: Int, pj: Int): Float = times[at(pi, pj)]

                    val gradT = Pair(
                        gradient(
                            notInside(i, j + 1),
                            notInside(i, j - 1),
                            t(i, j + 1),
                            t(i, j),
                            t(i, j - 1),
                        ),
                        gradient(
                            notInside(i + 1, j),
                            notInside(i - 1, j),
                            t(i + 1, j),
                            t(i, j),
                            t(i - 1, j),
                        ),
                    )

                    val jx = FloatArray(3)
                    val jy = FloatArray(3)
                    val ia = FloatArray(3)
                    val s = FloatArray(3) { 1.0e-20f }
                    for (k in (i - range)..(i + range)) {
                        val km = k - 1 + if (k == 1) 1 else 0
                        val kp = k - 1 - if (k == rows - 2) 1 else 0
                        for (l in (j - range)..(j + range)) {
                            val lm = l - 1 + if (l == 1) 1 else 0
                            val lp = l - 1 - if (l == cols - 2) 1 else 0
                            if (!(k > 0 && l > 0 && k < rows - 1 && l < cols - 1)) continue
                            if (!(notInside(k, l) &&
                                    (l - j) * (l - j) + (k - i) * (k - i) <= range * range)
                            ) {
                                continue
                            }
                            val rx = (j - l).toFloat()
                            val ry = (i - k).toFloat()
                            val length = rx * rx + ry * ry
                            if (length == 0f) continue
                            val dst = (1.0 / (length.toDouble() * kotlin.math.sqrt(length.toDouble()))).toFloat()
                            val lev = (1.0 / (1.0 + kotlin.math.abs(t(k, l) - t(i, j)))).toFloat()
                            var dir = rx * gradT.first + ry * gradT.second
                            if (kotlin.math.abs(dir.toDouble()) <= 0.01) dir = 0.000001f
                            val w = kotlin.math.abs(dst * lev * dir)
                            for (color in 0..2) {
                                val gradX = if (notInside(k, l + 1)) {
                                    if (notInside(k, l - 1)) {
                                        (integer(km, lp + 1, color) - integer(km, lm - 1, color)).toFloat() * 2f
                                    } else {
                                        (integer(km, lp + 1, color) - integer(km, lm, color)).toFloat()
                                    }
                                } else if (notInside(k, l - 1)) {
                                    (integer(km, lp, color) - integer(km, lm - 1, color)).toFloat()
                                } else {
                                    0f
                                }
                                val gradY = if (notInside(k + 1, l)) {
                                    if (notInside(k - 1, l)) {
                                        (integer(kp + 1, lm, color) - integer(km - 1, lm, color)).toFloat() * 2f
                                    } else {
                                        (integer(kp + 1, lm, color) - integer(km, lm, color)).toFloat()
                                    }
                                } else if (notInside(k - 1, l)) {
                                    (integer(kp, lm, color) - integer(km - 1, lm, color)).toFloat()
                                } else {
                                    0f
                                }
                                ia[color] += w * pixel(k - 1, l - 1, color)
                                jx[color] -= w * (gradX * rx)
                                jy[color] -= w * (gradY * ry)
                                s[color] += w
                            }
                        }
                    }

                    // The last grid row and column never reach here, but guard
                    // the image write anyway.
                    if (i - 1 !in 0 until imageHeight || j - 1 !in 0 until imageWidth) {
                        flags[at(i, j)] = BAND.toByte()
                        heap.push(i, j, time)
                        continue
                    }
                    val target = (i - 1) * imageWidth + (j - 1)
                    val channels = IntArray(3)
                    for (color in 0..2) {
                        val sat = ia[color] / s[color] +
                            (jx[color] + jy[color]) /
                            (kotlin.math.sqrt(jx[color] * jx[color] + jy[color] * jy[color]) + 1.0e-20f)
                        channels[color] = roundCast(sat)
                    }
                    val old = output[target]
                    output[target] = (old and 0xFF000000.toInt()) or
                        (channels[0] shl 16) or (channels[1] shl 8) or channels[2]

                    flags[at(i, j)] = BAND.toByte()
                    heap.push(i, j, time)
                }
            }
        }
    }

    /** The arrival times' central or one-sided difference along an axis. */
    private fun gradient(
        nextKnown: Boolean,
        previousKnown: Boolean,
        next: Float,
        here: Float,
        previous: Float,
    ): Float = when {
        nextKnown && previousKnown -> (next - previous) * 0.5f
        nextKnown -> next - here
        previousKnown -> here - previous
        else -> 0f
    }

    /** round_cast<uchar>: saturate_cast<uchar>(val + 0.5), ties to even. */
    private fun roundCast(value: Float): Int =
        Math.rint(value.toDouble() + 0.5).toInt().coerceIn(0, 255)
}
