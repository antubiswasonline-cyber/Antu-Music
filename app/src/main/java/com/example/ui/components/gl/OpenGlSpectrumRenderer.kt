package com.example.ui.components.gl

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * High-FPS OpenGL ES 2.0 FFT audio spectrum analyzer renderer supporting three real-time views:
 * - BARS: GPU-batched vertical gradient bars with ambient glow, reflection & floating peak-hold caps
 * - WATERFALL: Scrolling GPU spectrogram heatmap texture with bilinear filtering & 5-stop GLSL colormap
 * - PEAK_METER: Segmented LED-style vertical peak-hold spectrum + dedicated stereo L/R RMS/Peak ladders
 *
 * All vertex buffers and texture byte arrays are pre-allocated to keep GC pressure at zero per frame.
 */
class OpenGlSpectrumRenderer(
    private val bandCount: Int = 40,
    private val historyRows: Int = 96,
    private val onFpsMeasured: ((Int) -> Unit)? = null
) : GLSurfaceView.Renderer {

    private val history = SpectrumHistoryBuffer(bandCount = bandCount, historyRows = historyRows)

    private val spectrumRef = AtomicReference(FloatArray(bandCount))
    @Volatile private var peakLeftDb = -96f
    @Volatile private var peakRightDb = -96f
    @Volatile private var rmsLeftDb = -96f
    @Volatile private var rmsRightDb = -96f
    @Volatile private var viewMode: SpectrumViewMode = SpectrumViewMode.BARS
    @Volatile private var theme: GlSpectrumTheme = defaultDarkTheme()

    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var lastFrameNs = 0L
    private var fpsFrameCount = 0
    private var fpsWindowStartNs = 0L

    // OpenGL handles
    @Volatile var shadersReady: Boolean = false
        private set
    private var colorProgram = 0
    private var colorPosLoc = 0
    private var colorColLoc = 0

    private var wfProgram = 0
    private var wfPosLoc = 0
    private var wfUvLoc = 0
    private var wfTexLoc = 0
    private var wfBgLoc = 0
    private var wfLowLoc = 0
    private var wfMidLoc = 0
    private var wfHighLoc = 0
    private var wfPeakLoc = 0
    private var wfTextureId = 0
    private var wfTextureDirty = true

    // Pre-allocated vertex buffer: 6 floats per vertex (x, y, r, g, b, a)
    private val maxVertices = 28000
    private val vertexData = FloatArray(maxVertices * 6)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(maxVertices * 6 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private var vertexCount = 0

    // Static fullscreen quad for Waterfall spectrogram
    private val wfQuadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Direct byte buffer for fast glTexSubImage2D waterfall uploads
    private val wfUploadBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(bandCount * historyRows)
        .order(ByteOrder.nativeOrder())

    fun updateAudioFrame(
        spectrum: FloatArray,
        peakLeftDb: Float,
        peakRightDb: Float,
        rmsLeftDb: Float,
        rmsRightDb: Float
    ) {
        spectrumRef.set(spectrum)
        this.peakLeftDb = peakLeftDb
        this.peakRightDb = peakRightDb
        this.rmsLeftDb = rmsLeftDb
        this.rmsRightDb = rmsRightDb
    }

    fun setViewMode(mode: SpectrumViewMode) {
        viewMode = mode
    }

    fun setTheme(newTheme: GlSpectrumTheme) {
        theme = newTheme
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        colorProgram = linkProgram(COLOR_VERTEX_SHADER, COLOR_FRAGMENT_SHADER)
        colorPosLoc = GLES20.glGetAttribLocation(colorProgram, "aPos")
        colorColLoc = GLES20.glGetAttribLocation(colorProgram, "aColor")

        wfProgram = linkProgram(WATERFALL_VERTEX_SHADER, WATERFALL_FRAGMENT_SHADER)
        wfPosLoc = GLES20.glGetAttribLocation(wfProgram, "aPos")
        wfUvLoc = GLES20.glGetAttribLocation(wfProgram, "aUv")
        wfTexLoc = GLES20.glGetUniformLocation(wfProgram, "uTex")
        wfBgLoc = GLES20.glGetUniformLocation(wfProgram, "uBg")
        wfLowLoc = GLES20.glGetUniformLocation(wfProgram, "uLow")
        wfMidLoc = GLES20.glGetUniformLocation(wfProgram, "uMid")
        wfHighLoc = GLES20.glGetUniformLocation(wfProgram, "uHigh")
        wfPeakLoc = GLES20.glGetUniformLocation(wfProgram, "uPeak")

        createWaterfallTexture()
        shadersReady = colorProgram != 0 && wfProgram != 0
        lastFrameNs = System.nanoTime()
        fpsWindowStartNs = lastFrameNs
        fpsFrameCount = 0
        wfTextureDirty = true
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES20.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f else ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.08f)
        lastFrameNs = nowNs

        // Measure actual render FPS twice per second
        fpsFrameCount++
        val elapsedNs = nowNs - fpsWindowStartNs
        if (elapsedNs >= 500_000_000L) {
            val fps = ((fpsFrameCount * 1_000_000_000.0) / elapsedNs).toInt().coerceIn(0, 240)
            fpsFrameCount = 0
            fpsWindowStartNs = nowNs
            onFpsMeasured?.invoke(fps)
        }

        val pushedRow = history.step(
            rawSpectrum = spectrumRef.get(),
            leftPeakDb = peakLeftDb,
            rightPeakDb = peakRightDb,
            leftRmsDb = rmsLeftDb,
            rightRmsDb = rmsRightDb,
            dtSeconds = dt
        )
        if (pushedRow) wfTextureDirty = true

        val th = theme
        GLES20.glClearColor(th.background[0], th.background[1], th.background[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (!shadersReady) return
        vertexCount = 0
        when (viewMode) {
            SpectrumViewMode.BARS -> drawBarsMode(th)
            SpectrumViewMode.WATERFALL -> drawWaterfallMode(th)
            SpectrumViewMode.PEAK_METER -> drawPeakMeterMode(th)
        }
        flushColorBatch()
    }

    private fun drawBarsMode(th: GlSpectrumTheme) {
        val showReflection = surfaceHeight >= 150
        val baselineY = if (showReflection) -0.58f else -0.88f
        val maxH = if (showReflection) 1.46f else 1.72f
        val reflH = if (showReflection) 0.34f else 0f

        // Subtle horizontal dB grid lines
        val gridSteps = if (showReflection) 4 else 2
        val lineThick = (2.2f / surfaceHeight).coerceAtLeast(0.006f)
        for (g in 1..gridSteps) {
            val y = baselineY + maxH * (g.toFloat() / (gridSteps + 0.35f))
            addRect(-0.98f, y - lineThick * 0.5f, 0.98f, y + lineThick * 0.5f, th.grid)
        }
        // Baseline rule + soft horizon aura
        addGradRect(
            -0.98f, baselineY, 0.98f, baselineY + 0.08f,
            th.primary[0], th.primary[1], th.primary[2], 0.14f,
            th.primary[0], th.primary[1], th.primary[2], 0f
        )
        addRect(-0.98f, baselineY - lineThick * 0.8f, 0.98f, baselineY + lineThick * 0.8f,
            floatArrayOf(th.primary[0], th.primary[1], th.primary[2], 0.42f))

        val count = bandCount
        val totalW = 1.94f
        val startX = -0.97f
        val gap = (totalW / count) * 0.28f
        val barW = (totalW - gap * (count - 1)) / count
        val capH = (6.5f / surfaceHeight).coerceIn(0.015f, 0.042f)
        val capGap = (5.5f / surfaceHeight).coerceIn(0.012f, 0.030f)

        for (i in 0 until count) {
            val v = history.smoothed[i].coerceIn(0f, 1f)
            val p = history.peaks[i].coerceIn(0f, 1f)
            val x0 = startX + i * (barW + gap)
            val x1 = x0 + barW
            val h = (v * maxH).coerceAtLeast(0.012f)
            val yTop = baselineY + h

            // Wide ambient glow bloom behind energetic bars
            if (v > 0.10f) {
                val pad = barW * 0.55f
                val glowAlpha = (0.08f + 0.18f * v).coerceAtMost(0.28f)
                addGradRect(
                    x0 - pad, baselineY, x1 + pad, (yTop + pad * 0.85f).coerceAtMost(0.98f),
                    th.primary[0], th.primary[1], th.primary[2], glowAlpha * 0.20f,
                    th.tertiary[0], th.tertiary[1], th.tertiary[2], glowAlpha
                )
            }

            // 2-stage vibrant vertical gradient bar (secondary -> primary -> peak highlight)
            val midY = baselineY + h * 0.55f
            addGradRect(
                x0, baselineY, x1, midY,
                th.secondary[0], th.secondary[1], th.secondary[2], 0.86f,
                th.primary[0], th.primary[1], th.primary[2], 0.98f
            )
            addGradRect(
                x0, midY, x1, yTop,
                th.primary[0], th.primary[1], th.primary[2], 0.98f,
                th.tertiary[0], th.tertiary[1], th.tertiary[2], 1.0f
            )

            // Crisp bright crest tip
            if (v > 0.05f) {
                addRect(
                    x0, (yTop - capH * 0.65f).coerceAtLeast(baselineY), x1, yTop,
                    th.peakCap[0], th.peakCap[1], th.peakCap[2], (0.35f + 0.50f * v).coerceIn(0f, 0.9f)
                )
            }

            // Mirror reflection below baseline
            if (showReflection && v > 0.03f) {
                val rh = (v * reflH).coerceAtLeast(0.008f)
                addGradRect(
                    x0, baselineY - rh - 0.01f, x1, baselineY - 0.01f,
                    th.primary[0], th.primary[1], th.primary[2], 0.0f,
                    th.primary[0], th.primary[1], th.primary[2], 0.34f * v
                )
            }

            // Floating peak-hold cap
            if (p > 0.03f) {
                val py0 = (baselineY + p * maxH + capGap).coerceAtMost(0.96f - capH)
                addRect(
                    x0, py0, x1, py0 + capH,
                    th.peakCap[0], th.peakCap[1], th.peakCap[2], (0.50f + 0.50f * p).coerceIn(0f, 1f)
                )
            }
        }
    }

    private fun drawWaterfallMode(th: GlSpectrumTheme) {
        if (wfTextureDirty) {
            wfUploadBuffer.position(0)
            wfUploadBuffer.put(history.waterfallBytes)
            wfUploadBuffer.position(0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            GLES20.glTexSubImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                0,
                0,
                bandCount,
                historyRows,
                GLES20.GL_LUMINANCE,
                GLES20.GL_UNSIGNED_BYTE,
                wfUploadBuffer
            )
            wfTextureDirty = false
        }

        // Leave a slim strip at the top for live crest spectrum preview line
        val wfTop = 0.72f
        val wfBottom = -0.94f
        val wfLeft = -0.97f
        val wfRight = 0.97f

        val quad = floatArrayOf(
            // x, y, u, v (row 0 = top/newest -> v=0)
            wfLeft, wfBottom, 0f, 1f,
            wfRight, wfBottom, 1f, 1f,
            wfLeft, wfTop, 0f, 0f,
            wfRight, wfTop, 1f, 0f
        )
        wfQuadBuffer.position(0)
        wfQuadBuffer.put(quad)
        wfQuadBuffer.position(0)

        GLES20.glUseProgram(wfProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
        GLES20.glUniform1i(wfTexLoc, 0)

        GLES20.glUniform3f(wfBgLoc, th.background[0], th.background[1], th.background[2])
        GLES20.glUniform3f(wfLowLoc, th.secondary[0], th.secondary[1], th.secondary[2])
        GLES20.glUniform3f(wfMidLoc, th.primary[0], th.primary[1], th.primary[2])
        GLES20.glUniform3f(wfHighLoc, th.amber[0], th.amber[1], th.amber[2])
        GLES20.glUniform3f(wfPeakLoc, th.crimson[0], th.crimson[1], th.crimson[2])

        wfQuadBuffer.position(0)
        GLES20.glEnableVertexAttribArray(wfPosLoc)
        GLES20.glVertexAttribPointer(wfPosLoc, 2, GLES20.GL_FLOAT, false, 16, wfQuadBuffer)

        wfQuadBuffer.position(2)
        GLES20.glEnableVertexAttribArray(wfUvLoc)
        GLES20.glVertexAttribPointer(wfUvLoc, 2, GLES20.GL_FLOAT, false, 16, wfQuadBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(wfPosLoc)
        GLES20.glDisableVertexAttribArray(wfUvLoc)

        // Subtle horizontal separator between live crest bars and scrolling waterfall
        val lineThick = (2.2f / surfaceHeight).coerceAtLeast(0.006f)
        val tickCol = floatArrayOf(th.grid[0], th.grid[1], th.grid[2], 0.22f)
        addRect(wfLeft, wfTop - lineThick * 0.6f, wfRight, wfTop + lineThick * 0.6f, tickCol)

        // Mini live crest bar strip right above waterfall
        val barAreaBottom = wfTop + 0.03f
        val barAreaH = 0.21f
        val gap = (1.94f / bandCount) * 0.22f
        val barW = (1.94f - gap * (bandCount - 1)) / bandCount
        for (i in 0 until bandCount) {
            val v = history.smoothed[i].coerceIn(0f, 1f)
            val x0 = wfLeft + i * (barW + gap)
            val x1 = x0 + barW
            val yTop = barAreaBottom + (v * barAreaH).coerceAtLeast(0.008f)
            val segCol = when {
                v > 0.85f -> th.crimson
                v > 0.62f -> th.amber
                else -> th.primary
            }
            addGradRect(
                x0, barAreaBottom, x1, yTop,
                th.secondary[0], th.secondary[1], th.secondary[2], 0.72f,
                segCol[0], segCol[1], segCol[2], 1f
            )
        }
    }

    private fun drawPeakMeterMode(th: GlSpectrumTheme) {
        val bottomY = -0.90f
        val topY = 0.90f
        val totalH = topY - bottomY
        val segments = if (surfaceHeight >= 220) 20 else 14
        val segGap = totalH * 0.012f
        val segH = (totalH - segGap * (segments - 1)) / segments

        // Reserve right 16% for dedicated stereo L/R VU peak + RMS ladders
        val specLeft = -0.97f
        val specRight = 0.64f
        val specW = specRight - specLeft
        val meterBands = 24
        val gap = (specW / meterBands) * 0.22f
        val barW = (specW - gap * (meterBands - 1)) / meterBands
        val dimAlpha = if (th.isLight) 0.11f else 0.09f

        for (i in 0 until meterBands) {
            // Down-sample 40 FFT bands cleanly into 24 crisp LED columns via peak-picking
            val srcStart = (i * bandCount) / meterBands
            val srcEnd = (((i + 1) * bandCount) / meterBands).coerceAtLeast(srcStart + 1).coerceAtMost(bandCount)
            var bandVal = 0f
            var bandPeak = 0f
            for (b in srcStart until srcEnd) {
                if (history.smoothed[b] > bandVal) bandVal = history.smoothed[b]
                if (history.peaks[b] > bandPeak) bandPeak = history.peaks[b]
            }

            val litCount = (bandVal * segments + 0.01f).toInt().coerceIn(0, segments)
            val peakSeg = (bandPeak * segments).toInt().coerceIn(0, segments - 1)
            val x0 = specLeft + i * (barW + gap)
            val x1 = x0 + barW

            for (s in 0 until segments) {
                val y0 = bottomY + s * (segH + segGap)
                val y1 = y0 + segH
                val frac = (s + 1).toFloat() / segments
                val baseCol = when {
                    frac > 0.86f -> th.crimson
                    frac > 0.65f -> th.amber
                    else -> th.emerald
                }
                val isLit = s < litCount
                val isPeakCap = bandPeak > 0.03f && s == peakSeg
                val alpha = when {
                    isPeakCap -> 1.0f
                    isLit -> 0.92f
                    else -> dimAlpha
                }
                val col = if (isPeakCap) th.peakCap else baseCol
                addRect(x0, y0, x1, y1, col[0], col[1], col[2], alpha)
            }
        }

        // Subtle divider between FFT peak columns and Stereo L/R Master VU ladder
        val divW = (2.5f / surfaceWidth).coerceAtLeast(0.006f)
        addRect(0.69f - divW * 0.5f, bottomY, 0.69f + divW * 0.5f, topY,
            floatArrayOf(th.grid[0], th.grid[1], th.grid[2], 0.25f))

        // Stereo L and R LED ladders (RMS solid, Peak brighter, Peak-Hold crisp cap)
        drawVuColumn(0.74f, 0.84f, bottomY, segH, segGap, segments, history.leftRms, history.leftPeak, history.leftPeakHold, th)
        drawVuColumn(0.87f, 0.97f, bottomY, segH, segGap, segments, history.rightRms, history.rightPeak, history.rightPeakHold, th)
    }

    private fun drawVuColumn(
        x0: Float,
        x1: Float,
        bottomY: Float,
        segH: Float,
        segGap: Float,
        segments: Int,
        rms: Float,
        peak: Float,
        peakHold: Float,
        th: GlSpectrumTheme
    ) {
        val rmsSegs = (rms * segments + 0.01f).toInt().coerceIn(0, segments)
        val peakSegs = (peak * segments + 0.01f).toInt().coerceIn(0, segments)
        val holdIdx = (peakHold * segments).toInt().coerceIn(0, segments - 1)
        val dimAlpha = if (th.isLight) 0.12f else 0.10f

        for (s in 0 until segments) {
            val y0 = bottomY + s * (segH + segGap)
            val y1 = y0 + segH
            val frac = (s + 1).toFloat() / segments
            val baseCol = when {
                frac > 0.86f -> th.crimson
                frac > 0.65f -> th.amber
                else -> th.primary
            }
            val isHold = peakHold > 0.03f && s == holdIdx
            val isRms = s < rmsSegs
            val isPeak = s < peakSegs
            when {
                isHold -> addRect(x0, y0, x1, y1, th.peakCap[0], th.peakCap[1], th.peakCap[2], 1.0f)
                isRms -> addRect(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], 0.96f)
                isPeak -> addRect(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], 0.50f)
                else -> addRect(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], dimAlpha)
            }
        }
    }

    private fun addRect(x0: Float, y0: Float, x1: Float, y1: Float, c: FloatArray) {
        addRect(x0, y0, x1, y1, c[0], c[1], c[2], c[3])
    }

    private fun addRect(x0: Float, y0: Float, x1: Float, y1: Float, r: Float, g: Float, b: Float, a: Float) {
        addGradRect(x0, y0, x1, y1, r, g, b, a, r, g, b, a)
    }

    private fun addGradRect(
        x0: Float, y0: Float, x1: Float, y1: Float,
        br: Float, bg: Float, bb: Float, ba: Float,
        tr: Float, tg: Float, tb: Float, ta: Float
    ) {
        if (vertexCount + 6 > maxVertices) return
        var o = vertexCount * 6
        // Triangle 1
        vertexData[o++] = x0; vertexData[o++] = y0; vertexData[o++] = br; vertexData[o++] = bg; vertexData[o++] = bb; vertexData[o++] = ba
        vertexData[o++] = x1; vertexData[o++] = y0; vertexData[o++] = br; vertexData[o++] = bg; vertexData[o++] = bb; vertexData[o++] = ba
        vertexData[o++] = x0; vertexData[o++] = y1; vertexData[o++] = tr; vertexData[o++] = tg; vertexData[o++] = tb; vertexData[o++] = ta
        // Triangle 2
        vertexData[o++] = x0; vertexData[o++] = y1; vertexData[o++] = tr; vertexData[o++] = tg; vertexData[o++] = tb; vertexData[o++] = ta
        vertexData[o++] = x1; vertexData[o++] = y0; vertexData[o++] = br; vertexData[o++] = bg; vertexData[o++] = bb; vertexData[o++] = ba
        vertexData[o++] = x1; vertexData[o++] = y1; vertexData[o++] = tr; vertexData[o++] = tg; vertexData[o++] = tb; vertexData[o++] = ta
        vertexCount += 6
    }

    private fun flushColorBatch() {
        if (vertexCount <= 0) return
        vertexBuffer.position(0)
        vertexBuffer.put(vertexData, 0, vertexCount * 6)
        vertexBuffer.position(0)

        GLES20.glUseProgram(colorProgram)
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(colorPosLoc)
        GLES20.glVertexAttribPointer(colorPosLoc, 2, GLES20.GL_FLOAT, false, 24, vertexBuffer)

        vertexBuffer.position(2)
        GLES20.glEnableVertexAttribArray(colorColLoc)
        GLES20.glVertexAttribPointer(colorColLoc, 4, GLES20.GL_FLOAT, false, 24, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(colorPosLoc)
        GLES20.glDisableVertexAttribArray(colorColLoc)
    }

    private fun createWaterfallTexture() {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        wfTextureId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        wfUploadBuffer.position(0)
        wfUploadBuffer.put(history.waterfallBytes)
        wfUploadBuffer.position(0)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_LUMINANCE,
            bandCount,
            historyRows,
            0,
            GLES20.GL_LUMINANCE,
            GLES20.GL_UNSIGNED_BYTE,
            wfUploadBuffer
        )
    }

    private fun linkProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vsSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fsSource)
        if (fs == 0) {
            GLES20.glDeleteShader(vs)
            return 0
        }
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            GLES20.glDeleteProgram(program)
            return 0
        }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        if (shader == 0) return 0
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private companion object {
        const val COLOR_VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec4 aColor;
            varying vec4 vColor;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vColor = aColor;
            }
        """

        const val COLOR_FRAGMENT_SHADER = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        const val WATERFALL_VERTEX_SHADER = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
        """

        // Studio 5-stop spectrogram heatmap shader with subtle newest-row crest sheen & temporal fade
        const val WATERFALL_FRAGMENT_SHADER = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uBg;
            uniform vec3 uLow;
            uniform vec3 uMid;
            uniform vec3 uHigh;
            uniform vec3 uPeak;
            varying vec2 vUv;
            void main() {
                float raw = texture2D(uTex, vUv).r;
                float v = pow(clamp(raw, 0.0001, 1.0), 0.88);
                vec3 col;
                if (v < 0.20) {
                    col = mix(uBg, uLow * 0.72, v / 0.20);
                } else if (v < 0.45) {
                    col = mix(uLow * 0.72, uLow, (v - 0.20) / 0.25);
                } else if (v < 0.70) {
                    col = mix(uLow, uMid, (v - 0.45) / 0.25);
                } else if (v < 0.88) {
                    col = mix(uMid, uHigh, (v - 0.70) / 0.18);
                } else {
                    col = mix(uHigh, uPeak, (v - 0.88) / 0.12);
                }
                // Highlight newest incoming row slightly for crisp temporal tracking
                float crestBoost = 1.0 + (1.0 - smoothstep(0.0, 0.045, vUv.y)) * 0.30 * v;
                // Gentle temporal vignette so oldest history fades smoothly into the backdrop
                float fade = 1.0 - smoothstep(0.66, 1.0, vUv.y) * 0.62;
                gl_FragColor = vec4(mix(uBg, clamp(col * crestBoost, 0.0, 1.0), fade), 1.0);
            }
        """

        fun defaultDarkTheme() = GlSpectrumTheme(
            background = floatArrayOf(0.08f, 0.08f, 0.10f, 1f),
            grid = floatArrayOf(1f, 1f, 1f, 0.12f),
            primary = floatArrayOf(0.95f, 0.28f, 0.34f, 1f),
            secondary = floatArrayOf(0.32f, 0.56f, 0.92f, 1f),
            tertiary = floatArrayOf(1f, 0.62f, 0.42f, 1f),
            peakCap = floatArrayOf(1f, 1f, 1f, 0.95f),
            emerald = floatArrayOf(0.18f, 0.82f, 0.54f, 1f),
            amber = floatArrayOf(0.98f, 0.72f, 0.20f, 1f),
            crimson = floatArrayOf(0.96f, 0.25f, 0.32f, 1f),
            isLight = false
        )
    }
}
