package com.example.ui.components.gl

import android.opengl.GLES20
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.round

/**
 * Hardware-accelerated OpenGL ES 3.0 (with automatic ES 2.0 fallback) FFT spectrum analyzer renderer:
 * - BARS: Indexed GPU-batched vertical gradient bars with ambient glow, reflection & peak-hold caps
 * - WATERFALL: Immutable GL_R8 ring-buffer spectrogram with O(bands) row uploads, sub-row smooth
 *   scrolling, cubic-Hermite horizontal filtering, branchless 5-stop colormap & anti-banding dither
 * - PEAK_METER: Segmented LED-style vertical peak-hold spectrum + dedicated stereo L/R VU ladders
 *
 * All GPU resources (VAOs, ping-pong VBOs, static EBO, immutable texture) and CPU staging buffers
 * are pre-allocated once to eliminate per-frame GC churn, pipeline stalls, and render artifact lines.
 */
class OpenGlSpectrumRenderer(
    private val bandCount: Int = 40,
    private val historyRows: Int = 96,
    private val preferGlEs3: Boolean = true,
    private val onFpsMeasured: ((Int) -> Unit)? = null
) : GLSurfaceView.Renderer {

    private val history = SpectrumHistoryBuffer(
        bandCount = bandCount,
        historyRows = historyRows,
        maintainLinearWaterfall = false
    )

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

    // Runtime GL capability state (resolved in onSurfaceCreated from active context)
    private var isGlEs3Active = false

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
    private var wfTexSizeLoc = 0
    private var wfHeadRowLoc = 0
    private var wfLiveRowLoc = 0
    private var wfScrollPhaseLoc = 0

    private var wfTextureId = 0
    @Volatile private var wfFullUploadNeeded = true

    // GL ES 3.0 VAOs / VBOs / static quad EBO
    private val colorVaos = IntArray(COLOR_BUFFER_COUNT)
    private val colorVbos = IntArray(COLOR_BUFFER_COUNT)
    private var colorBufferIndex = 0
    private var quadEbo = 0
    private var wfVao = 0
    private var wfVbo = 0

    // Pre-allocated indexed quad staging buffer: 4 vertices per quad, 6 floats per vertex (x,y,r,g,b,a)
    private val maxQuads = 1024
    private val maxVertices = maxQuads * 4
    private val vertexData = FloatArray(maxVertices * FLOATS_PER_VERTEX)
    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(maxVertices * FLOATS_PER_VERTEX * BYTES_PER_FLOAT)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
    private val quadIndexBuffer: ShortBuffer = ByteBuffer
        .allocateDirect(maxQuads * 6 * BYTES_PER_SHORT)
        .order(ByteOrder.nativeOrder())
        .asShortBuffer()
    private var quadCount = 0

    // Static fullscreen quad for Waterfall spectrogram (never re-allocated or re-uploaded per frame)
    private val wfQuadData = floatArrayOf(
        // x, y, u, v (row 0 of quad -> bottom/oldest v=1; top/newest v=0)
        WF_LEFT, WF_BOTTOM, 0f, 1f,
        WF_RIGHT, WF_BOTTOM, 1f, 1f,
        WF_LEFT, WF_TOP, 0f, 0f,
        WF_RIGHT, WF_TOP, 1f, 0f
    )
    private val wfQuadBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(wfQuadData.size * BYTES_PER_FLOAT)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Direct byte buffers for O(bands) single-row & one-time full ring uploads
    private val wfFullUploadBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(bandCount * historyRows)
        .order(ByteOrder.nativeOrder())
    private val wfRowUploadBuffer: ByteBuffer = ByteBuffer
        .allocateDirect(bandCount)
        .order(ByteOrder.nativeOrder())

    init {
        // Populate static triangle indices for all quads once: (0,1,2, 2,1,3) per quad
        for (q in 0 until maxQuads) {
            val base = (q * 4).toShort()
            quadIndexBuffer.put(base)
            quadIndexBuffer.put((base + 1).toShort())
            quadIndexBuffer.put((base + 2).toShort())
            quadIndexBuffer.put((base + 2).toShort())
            quadIndexBuffer.put((base + 1).toShort())
            quadIndexBuffer.put((base + 3).toShort())
        }
        quadIndexBuffer.position(0)
        wfQuadBuffer.put(wfQuadData)
        wfQuadBuffer.position(0)
    }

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
        if (viewMode != mode) {
            viewMode = mode
            if (mode == SpectrumViewMode.WATERFALL) {
                wfFullUploadNeeded = true
            }
        }
    }

    fun setTheme(newTheme: GlSpectrumTheme) {
        theme = newTheme
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Reset stale handle references (context may have been recreated)
        resetHandles()

        val versionStr = GLES20.glGetString(GLES20.GL_VERSION).orEmpty()
        isGlEs3Active = preferGlEs3 && isOpenGlEs3OrHigher(versionStr)
        Log.i(TAG, "GL context ready: '$versionStr' (using ES ${if (isGlEs3Active) "3.0" else "2.0"} path)")

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glEnable(GLES20.GL_BLEND)
        // Preserve destination alpha at 1.0 so semi-transparent bars/glows never punch holes in SurfaceView
        GLES20.glBlendFuncSeparate(
            GLES20.GL_SRC_ALPHA,
            GLES20.GL_ONE_MINUS_SRC_ALPHA,
            GLES20.GL_ONE,
            GLES20.GL_ONE_MINUS_SRC_ALPHA
        )

        val colorVs = if (isGlEs3Active) COLOR_VERTEX_SHADER_ES3 else COLOR_VERTEX_SHADER_ES2
        val colorFs = if (isGlEs3Active) COLOR_FRAGMENT_SHADER_ES3 else COLOR_FRAGMENT_SHADER_ES2
        colorProgram = linkProgram(colorVs, colorFs)
        colorPosLoc = if (isGlEs3Active) 0 else GLES20.glGetAttribLocation(colorProgram, "aPos")
        colorColLoc = if (isGlEs3Active) 1 else GLES20.glGetAttribLocation(colorProgram, "aColor")

        val wfVs = if (isGlEs3Active) WATERFALL_VERTEX_SHADER_ES3 else WATERFALL_VERTEX_SHADER_ES2
        val wfFs = if (isGlEs3Active) WATERFALL_FRAGMENT_SHADER_ES3 else WATERFALL_FRAGMENT_SHADER_ES2
        wfProgram = linkProgram(wfVs, wfFs)
        wfPosLoc = if (isGlEs3Active) 0 else GLES20.glGetAttribLocation(wfProgram, "aPos")
        wfUvLoc = if (isGlEs3Active) 1 else GLES20.glGetAttribLocation(wfProgram, "aUv")
        wfTexLoc = GLES20.glGetUniformLocation(wfProgram, "uTex")
        wfBgLoc = GLES20.glGetUniformLocation(wfProgram, "uBg")
        wfLowLoc = GLES20.glGetUniformLocation(wfProgram, "uLow")
        wfMidLoc = GLES20.glGetUniformLocation(wfProgram, "uMid")
        wfHighLoc = GLES20.glGetUniformLocation(wfProgram, "uHigh")
        wfPeakLoc = GLES20.glGetUniformLocation(wfProgram, "uPeak")
        wfTexSizeLoc = GLES20.glGetUniformLocation(wfProgram, "uTexSize")
        wfHeadRowLoc = GLES20.glGetUniformLocation(wfProgram, "uHeadRow")
        wfLiveRowLoc = GLES20.glGetUniformLocation(wfProgram, "uLiveRow")
        wfScrollPhaseLoc = GLES20.glGetUniformLocation(wfProgram, "uScrollPhase")

        createGeometryBuffers()
        createWaterfallTexture()

        shadersReady = colorProgram != 0 && wfProgram != 0
        lastFrameNs = System.nanoTime()
        fpsWindowStartNs = lastFrameNs
        fpsFrameCount = 0
        wfFullUploadNeeded = true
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

        history.step(
            rawSpectrum = spectrumRef.get(),
            leftPeakDb = peakLeftDb,
            rightPeakDb = peakRightDb,
            leftRmsDb = rmsLeftDb,
            rightRmsDb = rmsRightDb,
            dtSeconds = dt
        )

        val th = theme
        GLES20.glClearColor(th.background[0], th.background[1], th.background[2], 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        if (!shadersReady) return
        quadCount = 0
        when (viewMode) {
            SpectrumViewMode.BARS -> drawBarsMode(th)
            SpectrumViewMode.WATERFALL -> drawWaterfallMode(th)
            SpectrumViewMode.PEAK_METER -> drawPeakMeterMode(th)
        }
        flushColorBatch()
    }

    fun release() {
        if (isGlEs3Active) {
            if (wfVao != 0) {
                GLES30.glDeleteVertexArrays(1, intArrayOf(wfVao), 0)
            }
            if (colorVaos[0] != 0 || colorVaos[1] != 0) {
                GLES30.glDeleteVertexArrays(COLOR_BUFFER_COUNT, colorVaos, 0)
            }
        }
        if (wfVbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(wfVbo), 0)
        if (quadEbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(quadEbo), 0)
        if (colorVbos[0] != 0 || colorVbos[1] != 0) {
            GLES20.glDeleteBuffers(COLOR_BUFFER_COUNT, colorVbos, 0)
        }
        if (wfTextureId != 0) GLES20.glDeleteTextures(1, intArrayOf(wfTextureId), 0)
        if (colorProgram != 0) GLES20.glDeleteProgram(colorProgram)
        if (wfProgram != 0) GLES20.glDeleteProgram(wfProgram)
        resetHandles()
    }

    private fun resetHandles() {
        shadersReady = false
        colorProgram = 0
        wfProgram = 0
        wfTextureId = 0
        quadEbo = 0
        wfVao = 0
        wfVbo = 0
        colorVaos.fill(0)
        colorVbos.fill(0)
        colorBufferIndex = 0
    }

    private fun drawBarsMode(th: GlSpectrumTheme) {
        val showReflection = surfaceHeight >= 150
        val baselineY = snapY(if (showReflection) -0.58f else -0.88f)
        val maxH = if (showReflection) 1.46f else 1.72f
        val reflH = if (showReflection) 0.34f else 0f

        // Pixel-snapped horizontal dB grid lines (eliminates shimmering/double-thick artifacts)
        val gridSteps = if (showReflection) 4 else 2
        val pxY = 2f / surfaceHeight
        val lineHalfH = pxY * 0.5f
        for (g in 1..gridSteps) {
            val y = snapY(baselineY + maxH * (g.toFloat() / (gridSteps + 0.35f)))
            addQuad(-0.98f, y - lineHalfH, 0.98f, y + lineHalfH, th.grid[0], th.grid[1], th.grid[2], th.grid[3])
        }
        // Baseline rule + soft horizon aura
        addGradQuad(
            -0.98f, baselineY, 0.98f, baselineY + 0.08f,
            th.primary[0], th.primary[1], th.primary[2], 0.14f,
            th.primary[0], th.primary[1], th.primary[2], 0f
        )
        addQuad(
            -0.98f, baselineY - lineHalfH, 0.98f, baselineY + lineHalfH,
            th.primary[0], th.primary[1], th.primary[2], 0.42f
        )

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
                addGradQuad(
                    x0 - pad, baselineY, x1 + pad, (yTop + pad * 0.85f).coerceAtMost(0.98f),
                    th.primary[0], th.primary[1], th.primary[2], glowAlpha * 0.20f,
                    th.tertiary[0], th.tertiary[1], th.tertiary[2], glowAlpha
                )
            }

            // 2-stage vibrant vertical gradient bar (secondary -> primary -> peak highlight)
            val midY = baselineY + h * 0.55f
            addGradQuad(
                x0, baselineY, x1, midY,
                th.secondary[0], th.secondary[1], th.secondary[2], 0.86f,
                th.primary[0], th.primary[1], th.primary[2], 0.98f
            )
            addGradQuad(
                x0, midY, x1, yTop,
                th.primary[0], th.primary[1], th.primary[2], 0.98f,
                th.tertiary[0], th.tertiary[1], th.tertiary[2], 1.0f
            )

            // Crisp bright crest tip
            if (v > 0.05f) {
                addQuad(
                    x0, (yTop - capH * 0.65f).coerceAtLeast(baselineY), x1, yTop,
                    th.peakCap[0], th.peakCap[1], th.peakCap[2], (0.35f + 0.50f * v).coerceIn(0f, 0.9f)
                )
            }

            // Mirror reflection below baseline
            if (showReflection && v > 0.03f) {
                val rh = (v * reflH).coerceAtLeast(0.008f)
                addGradQuad(
                    x0, baselineY - rh - 0.01f, x1, baselineY - 0.01f,
                    th.primary[0], th.primary[1], th.primary[2], 0.0f,
                    th.primary[0], th.primary[1], th.primary[2], 0.34f * v
                )
            }

            // Floating peak-hold cap
            if (p > 0.03f) {
                val py0 = snapY((baselineY + p * maxH + capGap).coerceAtMost(0.96f - capH))
                addQuad(
                    x0, py0, x1, py0 + capH,
                    th.peakCap[0], th.peakCap[1], th.peakCap[2], (0.50f + 0.50f * p).coerceIn(0f, 1f)
                )
            }
        }
    }

    private fun drawWaterfallMode(th: GlSpectrumTheme) {
        updateWaterfallTextureIncremental()

        GLES20.glUseProgram(wfProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
        GLES20.glUniform1i(wfTexLoc, 0)

        GLES20.glUniform3f(wfBgLoc, th.background[0], th.background[1], th.background[2])
        GLES20.glUniform3f(wfLowLoc, th.secondary[0], th.secondary[1], th.secondary[2])
        GLES20.glUniform3f(wfMidLoc, th.primary[0], th.primary[1], th.primary[2])
        GLES20.glUniform3f(wfHighLoc, th.amber[0], th.amber[1], th.amber[2])
        GLES20.glUniform3f(wfPeakLoc, th.crimson[0], th.crimson[1], th.crimson[2])

        GLES20.glUniform2f(wfTexSizeLoc, bandCount.toFloat(), historyRows.toFloat())
        GLES20.glUniform1f(wfHeadRowLoc, history.headRow.toFloat())
        GLES20.glUniform1f(wfLiveRowLoc, history.liveRow.toFloat())
        GLES20.glUniform1f(wfScrollPhaseLoc, history.scrollPhase)

        if (isGlEs3Active && wfVao != 0) {
            GLES30.glBindVertexArray(wfVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glBindVertexArray(0)
        } else {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, wfVbo)
            GLES20.glEnableVertexAttribArray(wfPosLoc)
            GLES20.glVertexAttribPointer(wfPosLoc, 2, GLES20.GL_FLOAT, false, WF_VERTEX_STRIDE_BYTES, 0)
            GLES20.glEnableVertexAttribArray(wfUvLoc)
            GLES20.glVertexAttribPointer(wfUvLoc, 2, GLES20.GL_FLOAT, false, WF_VERTEX_STRIDE_BYTES, 2 * BYTES_PER_FLOAT)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            GLES20.glDisableVertexAttribArray(wfPosLoc)
            GLES20.glDisableVertexAttribArray(wfUvLoc)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }

        // Pixel-snapped separator between live crest bars and scrolling waterfall
        val sepY = snapY(WF_TOP)
        val sepHalfH = (2f / surfaceHeight) * 0.5f
        addQuad(WF_LEFT, sepY - sepHalfH, WF_RIGHT, sepY + sepHalfH, th.grid[0], th.grid[1], th.grid[2], 0.24f)

        // Mini live crest bar strip right above waterfall
        val barAreaBottom = sepY + sepHalfH + (4f / surfaceHeight).coerceAtLeast(0.016f)
        val barAreaH = (0.96f - barAreaBottom).coerceAtLeast(0.12f)
        val totalW = WF_RIGHT - WF_LEFT
        val gap = (totalW / bandCount) * 0.22f
        val barW = (totalW - gap * (bandCount - 1)) / bandCount
        for (i in 0 until bandCount) {
            val v = history.smoothed[i].coerceIn(0f, 1f)
            val x0 = WF_LEFT + i * (barW + gap)
            val x1 = x0 + barW
            val yTop = barAreaBottom + (v * barAreaH).coerceAtLeast(0.008f)
            val segCol = when {
                v > 0.85f -> th.crimson
                v > 0.62f -> th.amber
                else -> th.primary
            }
            addGradQuad(
                x0, barAreaBottom, x1, yTop,
                th.secondary[0], th.secondary[1], th.secondary[2], 0.72f,
                segCol[0], segCol[1], segCol[2], 1f
            )
        }
    }

    private fun updateWaterfallTextureIncremental() {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
        val texFormat = if (isGlEs3Active) GLES30.GL_RED else GLES20.GL_LUMINANCE
        val pending = history.consumePendingRingUploads()

        if (wfFullUploadNeeded || pending >= historyRows) {
            wfFullUploadBuffer.position(0)
            wfFullUploadBuffer.put(history.waterfallRingBytes)
            wfFullUploadBuffer.position(0)
            GLES20.glTexSubImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                0,
                0,
                bandCount,
                historyRows,
                texFormat,
                GLES20.GL_UNSIGNED_BYTE,
                wfFullUploadBuffer
            )
            wfFullUploadNeeded = false
        } else if (pending > 0) {
            // Upload ONLY the newly committed ring rows (40 bytes per row — zero full-texture copy)
            val head = history.headRow
            val ring = history.waterfallRingBytes
            for (k in pending - 1 downTo 0) {
                val rowIdx = (head - k + historyRows) % historyRows
                wfRowUploadBuffer.position(0)
                wfRowUploadBuffer.put(ring, rowIdx * bandCount, bandCount)
                wfRowUploadBuffer.position(0)
                GLES20.glTexSubImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    0,
                    rowIdx,
                    bandCount,
                    1,
                    texFormat,
                    GLES20.GL_UNSIGNED_BYTE,
                    wfRowUploadBuffer
                )
            }
        }

        // Update staging liveRow (40 bytes) so sub-row scrolling blends continuously with zero pop
        val liveIdx = history.liveRow
        wfRowUploadBuffer.position(0)
        wfRowUploadBuffer.put(history.latestRowBytes, 0, bandCount)
        wfRowUploadBuffer.position(0)
        GLES20.glTexSubImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            0,
            liveIdx,
            bandCount,
            1,
            texFormat,
            GLES20.GL_UNSIGNED_BYTE,
            wfRowUploadBuffer
        )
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
                addQuad(x0, y0, x1, y1, col[0], col[1], col[2], alpha)
            }
        }

        // Pixel-snapped vertical divider between FFT peak columns and Stereo L/R Master VU ladder
        val divX = snapX(0.69f)
        val divHalfW = (2f / surfaceWidth) * 0.5f
        addQuad(divX - divHalfW, bottomY, divX + divHalfW, topY, th.grid[0], th.grid[1], th.grid[2], 0.25f)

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
                isHold -> addQuad(x0, y0, x1, y1, th.peakCap[0], th.peakCap[1], th.peakCap[2], 1.0f)
                isRms -> addQuad(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], 0.96f)
                isPeak -> addQuad(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], 0.50f)
                else -> addQuad(x0, y0, x1, y1, baseCol[0], baseCol[1], baseCol[2], dimAlpha)
            }
        }
    }

    private fun addQuad(x0: Float, y0: Float, x1: Float, y1: Float, r: Float, g: Float, b: Float, a: Float) {
        addGradQuad(x0, y0, x1, y1, r, g, b, a, r, g, b, a)
    }

    /**
     * Appends 4 indexed vertices (2 triangles via static EBO) — 33% fewer vertices & smaller VBO than unindexed quads.
     */
    private fun addGradQuad(
        x0: Float, y0: Float, x1: Float, y1: Float,
        br: Float, bg: Float, bb: Float, ba: Float,
        tr: Float, tg: Float, tb: Float, ta: Float
    ) {
        if (quadCount >= maxQuads) return
        var o = quadCount * 4 * FLOATS_PER_VERTEX
        // v0: bottom-left
        vertexData[o++] = x0; vertexData[o++] = y0; vertexData[o++] = br; vertexData[o++] = bg; vertexData[o++] = bb; vertexData[o++] = ba
        // v1: bottom-right
        vertexData[o++] = x1; vertexData[o++] = y0; vertexData[o++] = br; vertexData[o++] = bg; vertexData[o++] = bb; vertexData[o++] = ba
        // v2: top-left
        vertexData[o++] = x0; vertexData[o++] = y1; vertexData[o++] = tr; vertexData[o++] = tg; vertexData[o++] = tb; vertexData[o++] = ta
        // v3: top-right
        vertexData[o++] = x1; vertexData[o++] = y1; vertexData[o++] = tr; vertexData[o++] = tg; vertexData[o++] = tb; vertexData[o++] = ta
        quadCount++
    }

    private fun flushColorBatch() {
        if (quadCount <= 0) return
        val floatCount = quadCount * 4 * FLOATS_PER_VERTEX
        val byteCount = floatCount * BYTES_PER_FLOAT
        val indexCount = quadCount * 6

        vertexBuffer.position(0)
        vertexBuffer.put(vertexData, 0, floatCount)
        vertexBuffer.position(0)

        // Ping-pong VBOs + buffer orphaning avoids Adreno/Mali pipeline stalls
        val bufSlot = colorBufferIndex
        colorBufferIndex = (colorBufferIndex + 1) % COLOR_BUFFER_COUNT
        val vbo = colorVbos[bufSlot]

        GLES20.glUseProgram(colorProgram)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo)
        if (isGlEs3Active) {
            val totalCapacityBytes = maxVertices * FLOATS_PER_VERTEX * BYTES_PER_FLOAT
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, totalCapacityBytes, null, GLES30.GL_STREAM_DRAW)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, byteCount, vertexBuffer)

            GLES30.glBindVertexArray(colorVaos[bufSlot])
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount, GLES30.GL_UNSIGNED_SHORT, 0)
            GLES30.glBindVertexArray(0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        } else {
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, byteCount, vertexBuffer, GLES20.GL_STREAM_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
            GLES20.glEnableVertexAttribArray(colorPosLoc)
            GLES20.glVertexAttribPointer(colorPosLoc, 2, GLES20.GL_FLOAT, false, COLOR_VERTEX_STRIDE_BYTES, 0)
            GLES20.glEnableVertexAttribArray(colorColLoc)
            GLES20.glVertexAttribPointer(colorColLoc, 4, GLES20.GL_FLOAT, false, COLOR_VERTEX_STRIDE_BYTES, 2 * BYTES_PER_FLOAT)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0)
            GLES20.glDisableVertexAttribArray(colorPosLoc)
            GLES20.glDisableVertexAttribArray(colorColLoc)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        }
    }

    private fun createGeometryBuffers() {
        val totalColorBytes = maxVertices * FLOATS_PER_VERTEX * BYTES_PER_FLOAT

        // Static shared element index buffer for indexed quad rendering
        val eboIds = IntArray(1)
        GLES20.glGenBuffers(1, eboIds, 0)
        quadEbo = eboIds[0]
        quadIndexBuffer.position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
        GLES20.glBufferData(
            GLES20.GL_ELEMENT_ARRAY_BUFFER,
            maxQuads * 6 * BYTES_PER_SHORT,
            quadIndexBuffer,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)

        // Ping-pong dynamic VBOs for color batches (zero stall on mobile TBDR GPUs)
        GLES20.glGenBuffers(COLOR_BUFFER_COUNT, colorVbos, 0)
        if (isGlEs3Active) {
            GLES30.glGenVertexArrays(COLOR_BUFFER_COUNT, colorVaos, 0)
        }
        for (i in 0 until COLOR_BUFFER_COUNT) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, colorVbos[i])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, totalColorBytes, null, GLES20.GL_STREAM_DRAW)
            if (isGlEs3Active) {
                GLES30.glBindVertexArray(colorVaos[i])
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, colorVbos[i])
                GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, quadEbo)
                GLES30.glEnableVertexAttribArray(colorPosLoc)
                GLES30.glVertexAttribPointer(colorPosLoc, 2, GLES30.GL_FLOAT, false, COLOR_VERTEX_STRIDE_BYTES, 0)
                GLES30.glEnableVertexAttribArray(colorColLoc)
                GLES30.glVertexAttribPointer(colorColLoc, 4, GLES30.GL_FLOAT, false, COLOR_VERTEX_STRIDE_BYTES, 2 * BYTES_PER_FLOAT)
                GLES30.glBindVertexArray(0)
            }
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        // Static waterfall fullscreen quad VBO (+ VAO on ES 3.0)
        val wfIds = IntArray(1)
        GLES20.glGenBuffers(1, wfIds, 0)
        wfVbo = wfIds[0]
        wfQuadBuffer.position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, wfVbo)
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            wfQuadData.size * BYTES_PER_FLOAT,
            wfQuadBuffer,
            GLES20.GL_STATIC_DRAW
        )
        if (isGlEs3Active) {
            val vaoIds = IntArray(1)
            GLES30.glGenVertexArrays(1, vaoIds, 0)
            wfVao = vaoIds[0]
            GLES30.glBindVertexArray(wfVao)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, wfVbo)
            GLES30.glEnableVertexAttribArray(wfPosLoc)
            GLES30.glVertexAttribPointer(wfPosLoc, 2, GLES30.GL_FLOAT, false, WF_VERTEX_STRIDE_BYTES, 0)
            GLES30.glEnableVertexAttribArray(wfUvLoc)
            GLES30.glVertexAttribPointer(wfUvLoc, 2, GLES30.GL_FLOAT, false, WF_VERTEX_STRIDE_BYTES, 2 * BYTES_PER_FLOAT)
            GLES30.glBindVertexArray(0)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun createWaterfallTexture() {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        wfTextureId = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wfTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        // Clamp frequency axis (S) so bass never wraps into treble; repeat time axis (T) for GPU ring buffer
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)

        wfFullUploadBuffer.position(0)
        wfFullUploadBuffer.put(history.waterfallRingBytes)
        wfFullUploadBuffer.position(0)

        if (isGlEs3Active) {
            // Sized immutable GL_R8 storage in ES 3.0 avoids driver format conversion and mipmap reallocation
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_R8, bandCount, historyRows)
            GLES30.glTexSubImage2D(
                GLES30.GL_TEXTURE_2D,
                0,
                0,
                0,
                bandCount,
                historyRows,
                GLES30.GL_RED,
                GLES30.GL_UNSIGNED_BYTE,
                wfFullUploadBuffer
            )
        } else {
            GLES20.glTexImage2D(
                GLES20.GL_TEXTURE_2D,
                0,
                GLES20.GL_LUMINANCE,
                bandCount,
                historyRows,
                0,
                GLES20.GL_LUMINANCE,
                GLES20.GL_UNSIGNED_BYTE,
                wfFullUploadBuffer
            )
        }
    }

    private fun snapX(ndcX: Float): Float {
        val px = (ndcX * 0.5f + 0.5f) * surfaceWidth
        return (round(px - 0.5f) + 0.5f) / surfaceWidth * 2f - 1f
    }

    private fun snapY(ndcY: Float): Float {
        val py = (ndcY * 0.5f + 0.5f) * surfaceHeight
        return (round(py - 0.5f) + 0.5f) / surfaceHeight * 2f - 1f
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
            Log.e(TAG, "Shader link failed: ${GLES20.glGetProgramInfoLog(program)}")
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
            Log.e(TAG, "Shader compile failed (type=$type): ${GLES20.glGetShaderInfoLog(shader)}")
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    internal companion object {
        const val TAG = "OpenGlSpectrumRenderer"
        const val COLOR_BUFFER_COUNT = 2
        const val FLOATS_PER_VERTEX = 6
        const val BYTES_PER_FLOAT = 4
        const val BYTES_PER_SHORT = 2
        const val COLOR_VERTEX_STRIDE_BYTES = FLOATS_PER_VERTEX * BYTES_PER_FLOAT // 24 bytes
        const val WF_VERTEX_STRIDE_BYTES = 4 * BYTES_PER_FLOAT // 16 bytes

        const val WF_LEFT = -0.97f
        const val WF_RIGHT = 0.97f
        const val WF_BOTTOM = -0.94f
        const val WF_TOP = 0.72f

        fun isOpenGlEs3OrHigher(versionString: String): Boolean {
            // Standard format: "OpenGL ES 3.x ..."
            val match = Regex("""OpenGL ES(?:-CM)?\s+(\d+)\.(\d+)""").find(versionString) ?: return false
            val major = match.groupValues[1].toIntOrNull() ?: 0
            return major >= 3
        }

        // -------------------- OpenGL ES 3.0 Shaders --------------------

        const val COLOR_VERTEX_SHADER_ES3 = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec4 aColor;
            out vec4 vColor;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vColor = aColor;
            }
        """

        const val COLOR_FRAGMENT_SHADER_ES3 = """#version 300 es
            precision highp float;
            in vec4 vColor;
            out vec4 fragColor;
            void main() {
                fragColor = vColor;
            }
        """

        const val WATERFALL_VERTEX_SHADER_ES3 = """#version 300 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aUv;
            out vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
        """

        // Seamless ring-buffer spectrogram shader with C1 horizontal filtering,
        // continuous sub-row scrolling, branchless 5-stop ramp, and anti-banding dither.
        const val WATERFALL_FRAGMENT_SHADER_ES3 = """#version 300 es
            precision highp float;
            uniform sampler2D uTex;
            uniform vec3 uBg;
            uniform vec3 uLow;
            uniform vec3 uMid;
            uniform vec3 uHigh;
            uniform vec3 uPeak;
            uniform vec2 uTexSize;
            uniform float uHeadRow;
            uniform float uLiveRow;
            uniform float uScrollPhase;
            in vec2 vUv;
            out vec4 fragColor;

            vec3 heatmapColor(float v) {
                vec3 col = mix(uBg, uLow * 0.72, smoothstep(0.00, 0.20, v));
                col = mix(col, uLow, smoothstep(0.20, 0.45, v));
                col = mix(col, uMid, smoothstep(0.45, 0.70, v));
                col = mix(col, uHigh, smoothstep(0.70, 0.88, v));
                col = mix(col, uPeak, smoothstep(0.88, 1.00, v));
                return col;
            }

            void main() {
                float bands = max(uTexSize.x, 2.0);
                float rows = max(uTexSize.y, 4.0);

                // Smoothstep horizontal remap inside one GL_LINEAR fetch removes tent creases between bins
                float xScaled = clamp(vUv.x, 0.0, 1.0) * (bands - 1.0);
                float xInt = floor(xScaled);
                float xFrac = xScaled - xInt;
                float xSmooth = xFrac * xFrac * (3.0 - 2.0 * xFrac);
                float texU = (xInt + xSmooth + 0.5) / bands;

                // Seamless ring-buffer scrolling with 2-row guard band to prevent wrap-around bleed lines
                float usableRows = rows - 3.0;
                float yRows = clamp(vUv.y, 0.0, 1.0) * usableRows;
                float phase = clamp(uScrollPhase, 0.0, 0.9999);
                float rowCoord;
                if (yRows < phase && phase > 0.0005) {
                    rowCoord = uLiveRow + 0.5 - (yRows / phase);
                } else {
                    rowCoord = uHeadRow + 0.5 - (yRows - phase);
                }
                float texV = fract(rowCoord / rows);

                float raw = texture(uTex, vec2(texU, texV)).r;
                float v = pow(max(raw, 0.00001), 0.88) * smoothstep(0.004, 0.025, raw);

                vec3 col = heatmapColor(v);
                // Highlight newest incoming crest subtly for crisp temporal tracking
                float crestBoost = 1.0 + (1.0 - smoothstep(0.0, 0.045, vUv.y)) * 0.28 * v;
                // Gentle temporal vignette so oldest history fades smoothly into the backdrop
                float fade = 1.0 - smoothstep(0.68, 1.0, vUv.y) * 0.62;
                vec3 outRgb = mix(uBg, clamp(col * crestBoost, 0.0, 1.0), fade);

                // Subtle interleaved gradient dither eliminates 8-bit banding lines
                float dither = (fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5) / 255.0;
                fragColor = vec4(clamp(outRgb + dither, 0.0, 1.0), 1.0);
            }
        """

        // -------------------- OpenGL ES 2.0 Fallback Shaders --------------------

        const val COLOR_VERTEX_SHADER_ES2 = """
            attribute vec2 aPos;
            attribute vec4 aColor;
            varying vec4 vColor;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vColor = aColor;
            }
        """

        const val COLOR_FRAGMENT_SHADER_ES2 = """
            precision mediump float;
            varying vec4 vColor;
            void main() {
                gl_FragColor = vColor;
            }
        """

        const val WATERFALL_VERTEX_SHADER_ES2 = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            void main() {
                gl_Position = vec4(aPos, 0.0, 1.0);
                vUv = aUv;
            }
        """

        const val WATERFALL_FRAGMENT_SHADER_ES2 = """
            precision mediump float;
            uniform sampler2D uTex;
            uniform vec3 uBg;
            uniform vec3 uLow;
            uniform vec3 uMid;
            uniform vec3 uHigh;
            uniform vec3 uPeak;
            uniform vec2 uTexSize;
            uniform float uHeadRow;
            uniform float uLiveRow;
            uniform float uScrollPhase;
            varying vec2 vUv;

            void main() {
                float bands = max(uTexSize.x, 2.0);
                float rows = max(uTexSize.y, 4.0);
                float xScaled = clamp(vUv.x, 0.0, 1.0) * (bands - 1.0);
                float xInt = floor(xScaled);
                float xFrac = xScaled - xInt;
                float xSmooth = xFrac * xFrac * (3.0 - 2.0 * xFrac);
                float texU = (xInt + xSmooth + 0.5) / bands;

                float usableRows = rows - 3.0;
                float yRows = clamp(vUv.y, 0.0, 1.0) * usableRows;
                float phase = clamp(uScrollPhase, 0.0, 0.9999);
                float rowCoord;
                if (yRows < phase && phase > 0.0005) {
                    rowCoord = uLiveRow + 0.5 - (yRows / phase);
                } else {
                    rowCoord = uHeadRow + 0.5 - (yRows - phase);
                }
                float texV = fract(rowCoord / rows);

                float raw = texture2D(uTex, vec2(texU, texV)).r;
                float v = pow(max(raw, 0.00001), 0.88) * smoothstep(0.004, 0.025, raw);

                vec3 col = mix(uBg, uLow * 0.72, smoothstep(0.00, 0.20, v));
                col = mix(col, uLow, smoothstep(0.20, 0.45, v));
                col = mix(col, uMid, smoothstep(0.45, 0.70, v));
                col = mix(col, uHigh, smoothstep(0.70, 0.88, v));
                col = mix(col, uPeak, smoothstep(0.88, 1.00, v));

                float crestBoost = 1.0 + (1.0 - smoothstep(0.0, 0.045, vUv.y)) * 0.28 * v;
                float fade = 1.0 - smoothstep(0.68, 1.0, vUv.y) * 0.62;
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
