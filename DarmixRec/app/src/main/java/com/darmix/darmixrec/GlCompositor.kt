package com.darmix.darmixrec

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GlMask(val mode: Int, val rect0: FloatArray?, val rect1: FloatArray?)

internal class GlCompositor(
    private val encoderSurface: Surface,
    private val inW: Int,
    private val inH: Int,
    private val outW: Int,
    private val outH: Int,
    private val crop: FloatArray,
    fps: Int,
    private val clock: RecordingClock,
    private val maskProvider: () -> GlMask?,
    private val onFirstFrame: () -> Unit,
) {
    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142

        const val VERTEX = """
            attribute vec4 aPos;
            attribute vec2 aSt;
            varying vec2 vSt;
            void main() {
                gl_Position = aPos;
                vSt = aSt;
            }
        """

        const val COMPOSE = """
            #extension GL_OES_EGL_image_external : require
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            varying vec2 vSt;
            uniform samplerExternalOES uCam;
            uniform sampler2D uPrev;
            uniform mat4 uTexMatrix;
            uniform int uMode;
            uniform vec4 uRect0;
            uniform vec4 uRect1;
            uniform float uEps;
            vec4 cam(vec2 st) {
                return texture2D(uCam, (uTexMatrix * vec4(st, 0.0, 1.0)).xy);
            }
            bool inside(vec4 r, vec2 p) {
                return r.x < r.z && p.x >= r.x && p.x <= r.z && p.y >= r.y && p.y <= r.w;
            }
            bool blacked(vec4 r) {
                vec3 c = cam(vec2((r.x + r.z) * 0.5, (r.y + r.w) * 0.5)).rgb;
                return max(c.r, max(c.g, c.b)) < 0.05;
            }
            vec4 repair(vec4 r, vec2 p) {
                if (uMode == 1) {
                    vec4 left = cam(vec2(max(r.x - uEps, 0.0), p.y));
                    vec4 right = cam(vec2(min(r.z + uEps, 1.0), p.y));
                    float t = (p.x - r.x) / max(r.z - r.x, 0.00001);
                    return mix(left, right, t);
                }
                return texture2D(uPrev, p);
            }
            void main() {
                if (uMode != 0) {
                    if (inside(uRect0, vSt) && blacked(uRect0)) {
                        gl_FragColor = repair(uRect0, vSt);
                        return;
                    }
                    if (inside(uRect1, vSt) && blacked(uRect1)) {
                        gl_FragColor = repair(uRect1, vSt);
                        return;
                    }
                }
                gl_FragColor = cam(vSt);
            }
        """

        const val PRESENT = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            varying vec2 vSt;
            uniform sampler2D uTex;
            uniform vec4 uCrop;
            void main() {
                gl_FragColor = texture2D(uTex, uCrop.xy + vSt * (uCrop.zw - uCrop.xy));
            }
        """
    }

    private val thread = HandlerThread("DarmixRec-gl", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private val intervalNs = 1_000_000_000L / fps.coerceAtLeast(1)

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var oesTexture = 0
    private val fboTextures = IntArray(2)
    private val framebuffers = IntArray(2)
    private var current = 0
    private var composeProgram = 0
    private var presentProgram = 0
    private lateinit var quad: FloatBuffer
    private lateinit var surfaceTexture: SurfaceTexture
    private val texMatrix = FloatArray(16)
    private val noRect = floatArrayOf(1f, 1f, 0f, 0f)

    lateinit var inputSurface: Surface
        private set

    @Volatile var framesRendered = 0
        private set

    @Volatile var framesMissed = 0
        private set

    private var gapTracking = false

    private var hasFrame = false
    private var recording = false
    private var paused = false
    private var lastRenderNs = 0L
    private var lastPtsNs = -1L
    private var firstFrameReported = false
    @Volatile private var failure: Throwable? = null

    private val keepAlive = object : Runnable {
        override fun run() {
            if (!recording) return
            val now = System.nanoTime()
            if (!paused && hasFrame && now - lastRenderNs >= intervalNs) render(now)
            handler.postDelayed(this, intervalNs / 1_000_000L)
        }
    }

    fun init() {
        val latch = CountDownLatch(1)
        handler.post {
            try {
                setupEgl()
                setupGl()
            } catch (e: Throwable) {
                failure = e
            }
            latch.countDown()
        }
        latch.await(5, TimeUnit.SECONDS)
        failure?.let { throw it }
        if (!::inputSurface.isInitialized) error("OpenGL no respondió a tiempo")
    }

    fun start() {
        handler.post {
            paused = false
            recording = true
            gapTracking = false
            handler.post(keepAlive)
        }
    }

    fun pause() {
        handler.post {
            if (recording && !paused) paused = true
        }
    }

    fun resume() {
        handler.post {
            if (recording && paused) {
                paused = false
                gapTracking = false
            }
        }
    }

    fun stop() {
        val latch = CountDownLatch(1)
        handler.post {
            recording = false
            handler.removeCallbacks(keepAlive)
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
    }

    fun release() {
        val latch = CountDownLatch(1)
        handler.post {
            try {
                if (::surfaceTexture.isInitialized) surfaceTexture.release()
                if (::inputSurface.isInitialized) inputSurface.release()
                if (composeProgram != 0) GLES20.glDeleteProgram(composeProgram)
                if (presentProgram != 0) GLES20.glDeleteProgram(presentProgram)
                GLES20.glDeleteFramebuffers(2, framebuffers, 0)
                GLES20.glDeleteTextures(2, fboTextures, 0)
                GLES20.glDeleteTextures(1, intArrayOf(oesTexture), 0)
            } catch (_: Throwable) {
            }
            try {
                if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                    if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
                    EGL14.eglReleaseThread()
                    EGL14.eglTerminate(eglDisplay)
                }
            } catch (_: Throwable) {
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        thread.quitSafely()
    }

    private fun onFrameAvailable() {
        try {
            surfaceTexture.updateTexImage()
        } catch (_: Throwable) {
            return
        }
        hasFrame = true
        if (!recording || paused) return
        val now = System.nanoTime()
        if (now - lastRenderNs >= intervalNs - 2_000_000L) render(now)
    }

    private fun render(now: Long) {
        try {
            surfaceTexture.getTransformMatrix(texMatrix)
            val mask = try {
                maskProvider()
            } catch (_: Throwable) {
                null
            }

            val target = current
            val previous = 1 - current
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[target])
            GLES20.glViewport(0, 0, inW, inH)
            GLES20.glUseProgram(composeProgram)
            bindQuad(composeProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(composeProgram, "uCam"), 0)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTextures[previous])
            GLES20.glUniform1i(GLES20.glGetUniformLocation(composeProgram, "uPrev"), 1)
            GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(composeProgram, "uTexMatrix"), 1, false, texMatrix, 0)
            GLES20.glUniform1i(GLES20.glGetUniformLocation(composeProgram, "uMode"), mask?.mode ?: 0)
            val r0 = mask?.rect0 ?: noRect
            val r1 = mask?.rect1 ?: noRect
            GLES20.glUniform4f(GLES20.glGetUniformLocation(composeProgram, "uRect0"), r0[0], r0[1], r0[2], r0[3])
            GLES20.glUniform4f(GLES20.glGetUniformLocation(composeProgram, "uRect1"), r1[0], r1[1], r1[2], r1[3])
            GLES20.glUniform1f(GLES20.glGetUniformLocation(composeProgram, "uEps"), 1.5f / inW)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, outW, outH)
            GLES20.glUseProgram(presentProgram)
            bindQuad(presentProgram)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTextures[target])
            GLES20.glUniform1i(GLES20.glGetUniformLocation(presentProgram, "uTex"), 0)
            GLES20.glUniform4f(GLES20.glGetUniformLocation(presentProgram, "uCrop"), crop[0], crop[1], crop[2], crop[3])
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            var pts = clock.elapsedNs(now).coerceAtLeast(0L)
            if (pts <= lastPtsNs) pts = lastPtsNs + 1_000L
            lastPtsNs = pts
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, pts)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            current = previous
            if (gapTracking) {
                val gap = now - lastRenderNs
                if (gap * 2 >= intervalNs * 5) framesMissed += (gap / intervalNs).toInt() - 1
            }
            gapTracking = true
            lastRenderNs = now
            framesRendered++
            if (!firstFrameReported) {
                firstFrameReported = true
                onFirstFrame()
            }
        } catch (_: Throwable) {
        }
    }

    private fun bindQuad(program: Int) {
        val pos = GLES20.glGetAttribLocation(program, "aPos")
        val st = GLES20.glGetAttribLocation(program, "aSt")
        quad.position(0)
        GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(pos)
        quad.position(2)
        GLES20.glVertexAttribPointer(st, 2, GLES20.GL_FLOAT, false, 16, quad)
        GLES20.glEnableVertexAttribArray(st)
    }

    private fun setupEgl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "sin pantalla EGL" }
        val version = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "no se pudo iniciar EGL" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "sin configuración EGL compatible"
        }
        val config = configs[0]!!
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            config,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "sin contexto EGL" }
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, encoderSurface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "sin superficie EGL" }
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "no se pudo activar EGL" }
    }

    private fun setupGl() {
        quad = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f))
            position(0)
        }
        composeProgram = program(VERTEX, COMPOSE)
        presentProgram = program(VERTEX, PRESENT)

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        oesTexture = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexture)
        textureParams(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)

        GLES20.glGenTextures(2, fboTextures, 0)
        GLES20.glGenFramebuffers(2, framebuffers, 0)
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, fboTextures[i])
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, inW, inH, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            textureParams(GLES20.GL_TEXTURE_2D)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[i])
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, fboTextures[i], 0)
            check(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) { "framebuffer incompleto" }
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)

        surfaceTexture = SurfaceTexture(oesTexture).apply {
            setDefaultBufferSize(inW, inH)
            setOnFrameAvailableListener({ onFrameAvailable() }, handler)
        }
        inputSurface = Surface(surfaceTexture)
    }

    private fun textureParams(target: Int) {
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(target, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun program(vertex: String, fragment: String): Int {
        val vs = shader(GLES20.GL_VERTEX_SHADER, vertex.trimIndent())
        val fs = shader(GLES20.GL_FRAGMENT_SHADER, fragment.trimIndent())
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val status = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "error de shader: ${GLES20.glGetProgramInfoLog(p)}" }
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return p
    }

    private fun shader(type: Int, source: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, source)
        GLES20.glCompileShader(s)
        val status = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "error de shader: ${GLES20.glGetShaderInfoLog(s)}" }
        return s
    }
}
