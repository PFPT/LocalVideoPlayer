package com.pfpt.localvideoplayer.player

import android.app.Activity
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.pfpt.localvideoplayer.MainActivity
import com.pfpt.localvideoplayer.R
import com.pfpt.localvideoplayer.ui.components.FloatingActionControls
import com.pfpt.localvideoplayer.ui.components.FloatingTransportControls
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
object FloatingPlayerWindow {
    private const val CONTROLS_HIDE_MS = 3_000L
    private const val CORNER_DP = 48

    private var root: FrameLayout? = null
    private var contentView: FrameLayout? = null
    private var playerView: PlayerView? = null
    private var windowManager: WindowManager? = null
    private var playbackListener: Player.Listener? = null
    private var boundPlayer: Player? = null
    private var videoWidth: Int = 0
    private var videoHeight: Int = 0
    private var savedX: Int? = null
    private var savedY: Int? = null
    private var savedWidth: Int? = null
    private var savedHeight: Int? = null
    private var callbacksRegistered = false
    private var transport: View? = null
    private var topActions: View? = null
    private var overlayOwner: OverlayComposeOwner? = null
    private var awaitingOverlayPermission = false
    private var playing by mutableStateOf(false)
    private var hasPrevious by mutableStateOf(false)
    private var hasNext by mutableStateOf(false)
    private var controlsVisible = false
    private var pendingTap: Runnable? = null
    private val hideControls = Runnable { setControlsVisible(false) }

    private val callbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            relayout()
        }

        override fun onLowMemory() = Unit
    }

    fun isAttached(): Boolean = root != null

    fun request(context: Context): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            awaitingOverlayPermission = true
            Toast.makeText(
                context,
                context.getString(R.string.overlay_permission_required),
                Toast.LENGTH_SHORT,
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return false
        }
        awaitingOverlayPermission = false
        return show()
    }

    fun openIfOverlayGranted(context: Context): Boolean {
        if (!awaitingOverlayPermission) return false
        if (!Settings.canDrawOverlays(context)) return false
        awaitingOverlayPermission = false
        return show()
    }

    fun clearOverlayRetry() {
        awaitingOverlayPermission = false
    }

    private fun show(): Boolean {
        if (FloatingPlayback.isShowing() || isAttached()) return false
        FloatingPlayback.setShowing(true)
        return true
    }

    fun attach(context: Context, videoWidth: Int, videoHeight: Int): Boolean {
        if (root != null) return true
        val player = PlayerSession.current() ?: return false
        val app = context.applicationContext
        val manager = app.getSystemService(WindowManager::class.java)
        this.videoWidth = videoWidth
        this.videoHeight = videoHeight
        val (screenWidth, screenHeight) = screenSize(manager)
        val (defaultWidth, defaultHeight) = floatingWindowSize(screenWidth, screenHeight, videoWidth, videoHeight)
        val margin = dp(app, 16)
        val width = savedWidth ?: defaultWidth
        val height = savedHeight ?: defaultHeight
        val placed = fitFloatingFrame(
            FloatingFrame(
                x = savedX ?: (screenWidth - width - margin),
                y = savedY ?: margin,
                width = width,
                height = height,
            ),
            screenWidth,
            screenHeight,
        )
        val frame = FrameLayout(app)
        frame.clipChildren = false
        val content = FrameLayout(app)
        val background = GradientDrawable().apply {
            setColor(android.graphics.Color.BLACK)
            cornerRadius = dp(app, 12).toFloat()
        }
        content.background = background
        content.outlineProvider = ViewOutlineProvider.BACKGROUND
        content.clipToOutline = true
        val surface = LayoutInflater.from(app).inflate(R.layout.floating_player_view, content, false) as PlayerView
        surface.player = player
        content.addView(
            surface,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val drag = View(app)
        content.addView(
            drag,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val cornerSize = dp(app, CORNER_DP)
        val handles = FloatingCorner.entries.associateWith { corner ->
            View(app).also { handle ->
                content.addView(
                    handle,
                    FrameLayout.LayoutParams(cornerSize, cornerSize, Gravity.TOP or Gravity.LEFT),
                )
                handle.setOnTouchListener(cornerTouch(frame, content, manager, app, corner))
            }
        }
        content.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val widthPx = content.width
            val heightPx = content.height
            handles.forEach { (corner, handle) ->
                val placed = floatingCornerHandle(widthPx, heightPx, cornerSize, corner)
                handle.x = placed.x.toFloat()
                handle.y = placed.y.toFloat()
            }
        }
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                syncTransport()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncTransport()
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                syncTransport()
            }
        }
        player.addListener(listener)
        val owner = ensureOverlayOwner()
        val bar = floatingCompose(app, owner) {
            FloatingTransportControls(
                playing = playing,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                onPrevious = {
                    if (!hasPrevious) return@FloatingTransportControls
                    PlayerSession.skipBy(-1)
                    syncTransport()
                    scheduleHide(frame)
                },
                onPlayPause = {
                    PlayerSession.togglePlayPause()
                    syncTransport()
                    scheduleHide(frame)
                },
                onNext = {
                    if (!hasNext) return@FloatingTransportControls
                    PlayerSession.skipBy(1)
                    syncTransport()
                    scheduleHide(frame)
                },
            )
        }
        content.addView(
            bar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ),
        )
        val actions = floatingCompose(app, owner) {
            FloatingActionControls(
                onOpen = { openApp(app) },
                onClose = { dismiss(pause = true) },
            )
        }
        content.addView(
            actions,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END,
            ).apply {
                val inset = dp(app, 6)
                topMargin = inset
                marginEnd = inset
            },
        )
        frame.addView(
            content,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        val params = WindowManager.LayoutParams(
            placed.width,
            placed.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = placed.x
            y = placed.y
        }
        val slop = ViewConfiguration.get(app).scaledTouchSlop
        val doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout().toLong()
        drag.setOnTouchListener(object : View.OnTouchListener {
            private var originX = 0
            private var originY = 0
            private var touchX = 0f
            private var touchY = 0f
            private var moved = false

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                val layout = frame.layoutParams as WindowManager.LayoutParams
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        originX = layout.x
                        originY = layout.y
                        touchX = event.rawX
                        touchY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchX).toInt()
                        val dy = (event.rawY - touchY).toInt()
                        if (abs(dx) > slop || abs(dy) > slop) {
                            moved = true
                            cancelPendingTap(frame)
                        }
                        if (moved) {
                            val (widthPx, heightPx) = screenSize(manager)
                            layout.x = clampWindowOffset(originX + dx, 0, widthPx - layout.width)
                            layout.y = clampWindowOffset(originY + dy, 0, heightPx - layout.height)
                            manager.updateViewLayout(frame, layout)
                            rememberFrame(layout)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        when (
                            floatingPointerAction(
                                movedPastSlop = moved,
                                secondTapWithinTimeout = pendingTap != null,
                            )
                        ) {
                            FloatingPointerAction.Move -> Unit
                            FloatingPointerAction.OpenPlayer -> {
                                cancelPendingTap(frame)
                                openApp(app)
                            }
                            FloatingPointerAction.ToggleControls -> {
                                val task = Runnable {
                                    pendingTap = null
                                    setControlsVisible(!controlsVisible)
                                }
                                pendingTap = task
                                frame.postDelayed(task, doubleTapTimeout)
                            }
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> return true
                    else -> return false
                }
            }
        })
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        frame.setViewTreeViewModelStoreOwner(owner)
        try {
            manager.addView(frame, params)
        } catch (error: SecurityException) {
            player.removeListener(listener)
            surface.player = null
            releaseOverlayOwner()
            return false
        } catch (error: WindowManager.BadTokenException) {
            player.removeListener(listener)
            surface.player = null
            releaseOverlayOwner()
            return false
        }
        root = frame
        contentView = content
        playerView = surface
        windowManager = manager
        playbackListener = listener
        boundPlayer = player
        transport = bar
        topActions = actions
        controlsVisible = false
        syncTransport()
        rememberFrame(params)
        if (!callbacksRegistered) {
            app.registerComponentCallbacks(callbacks)
            callbacksRegistered = true
        }
        return true
    }

    fun dismiss(pause: Boolean) {
        val frame = root
        val manager = windowManager
        frame?.removeCallbacks(hideControls)
        cancelPendingTap(frame)
        settleContent()
        if (frame != null && manager != null) {
            val layout = frame.layoutParams as? WindowManager.LayoutParams
            if (layout != null) rememberFrame(layout)
            val player = boundPlayer
            val listener = playbackListener
            if (pause) player?.pause()
            if (player != null && listener != null) {
                player.removeListener(listener)
            }
            playerView?.player = null
            manager.removeViewImmediate(frame)
        }
        val app = frame?.context?.applicationContext
        if (callbacksRegistered && app != null) {
            app.unregisterComponentCallbacks(callbacks)
            callbacksRegistered = false
        }
        root = null
        contentView = null
        playerView = null
        windowManager = null
        playbackListener = null
        boundPlayer = null
        transport = null
        topActions = null
        releaseOverlayOwner()
        controlsVisible = false
        playing = false
        hasPrevious = false
        hasNext = false
        FloatingPlayback.setShowing(false)
    }

    private fun relayout() {
        settleContent()
        val frame = root ?: return
        val manager = windowManager ?: return
        val layout = frame.layoutParams as? WindowManager.LayoutParams ?: return
        val (screenWidth, screenHeight) = screenSize(manager)
        val fitted = fitFloatingFrame(
            FloatingFrame(layout.x, layout.y, layout.width, layout.height),
            screenWidth,
            screenHeight,
        )
        layout.x = fitted.x
        layout.y = fitted.y
        layout.width = fitted.width
        layout.height = fitted.height
        manager.updateViewLayout(frame, layout)
        rememberFrame(layout)
    }

    private fun cornerTouch(
        frame: FrameLayout,
        content: FrameLayout,
        manager: WindowManager,
        context: Context,
        corner: FloatingCorner,
    ): View.OnTouchListener {
        return object : View.OnTouchListener {
            private var origin = FloatingFrame(0, 0, 1, 1)
            private var downX = 0
            private var downY = 0
            private var ratio = 16f / 9f
            private var tracking = false

            override fun onTouch(view: View, event: MotionEvent): Boolean {
                val layout = frame.layoutParams as WindowManager.LayoutParams
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        origin = FloatingFrame(layout.x, layout.y, layout.width, layout.height)
                        downX = event.rawX.toInt()
                        downY = event.rawY.toInt()
                        ratio = windowRatio(layout)
                        tracking = true
                        setControlsVisible(false)
                        val (screenWidth, screenHeight) = screenSize(manager)
                        val expanded = expandedFrame(origin, corner, screenWidth, screenHeight)
                        layout.x = expanded.x
                        layout.y = expanded.y
                        layout.width = expanded.width
                        layout.height = expanded.height
                        stickContent(content, origin, expanded, corner)
                        manager.updateViewLayout(frame, layout)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!tracking) return true
                        val (screenWidth, screenHeight) = screenSize(manager)
                        val resized = resizeFloatingFrame(
                            origin = origin,
                            corner = corner,
                            fingerX = event.rawX.toInt(),
                            fingerY = event.rawY.toInt(),
                            downX = downX,
                            downY = downY,
                            ratio = ratio,
                            minWidth = floatingMinWidthPx(
                                minOf(screenWidth, screenHeight),
                                context.resources.displayMetrics.density,
                            ),
                            screenWidth = screenWidth,
                            screenHeight = screenHeight,
                        )
                        val scale = resized.width.toFloat() / origin.width.coerceAtLeast(1)
                        content.scaleX = scale
                        content.scaleY = scale
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        tracking = false
                        settleContent()
                        return true
                    }
                    else -> return false
                }
            }
        }
    }

    private fun expandedFrame(
        origin: FloatingFrame,
        corner: FloatingCorner,
        screenWidth: Int,
        screenHeight: Int,
    ): FloatingFrame {
        return when (corner) {
            FloatingCorner.BottomRight -> FloatingFrame(
                origin.x,
                origin.y,
                (screenWidth - origin.x).coerceAtLeast(origin.width),
                (screenHeight - origin.y).coerceAtLeast(origin.height),
            )
            FloatingCorner.TopLeft -> FloatingFrame(
                0,
                0,
                (origin.x + origin.width).coerceAtLeast(origin.width),
                (origin.y + origin.height).coerceAtLeast(origin.height),
            )
            FloatingCorner.TopRight -> FloatingFrame(
                origin.x,
                0,
                (screenWidth - origin.x).coerceAtLeast(origin.width),
                (origin.y + origin.height).coerceAtLeast(origin.height),
            )
            FloatingCorner.BottomLeft -> FloatingFrame(
                0,
                origin.y,
                (origin.x + origin.width).coerceAtLeast(origin.width),
                (screenHeight - origin.y).coerceAtLeast(origin.height),
            )
        }
    }

    private fun stickContent(
        content: FrameLayout,
        origin: FloatingFrame,
        expanded: FloatingFrame,
        corner: FloatingCorner,
    ) {
        val params = content.layoutParams as FrameLayout.LayoutParams
        params.width = origin.width
        params.height = origin.height
        params.gravity = Gravity.TOP or Gravity.LEFT
        params.leftMargin = when (corner) {
            FloatingCorner.TopLeft, FloatingCorner.BottomLeft -> expanded.width - origin.width
            FloatingCorner.TopRight, FloatingCorner.BottomRight -> 0
        }
        params.topMargin = when (corner) {
            FloatingCorner.TopLeft, FloatingCorner.TopRight -> expanded.height - origin.height
            FloatingCorner.BottomLeft, FloatingCorner.BottomRight -> 0
        }
        content.pivotX = when (corner) {
            FloatingCorner.TopLeft, FloatingCorner.BottomLeft -> origin.width.toFloat()
            FloatingCorner.TopRight, FloatingCorner.BottomRight -> 0f
        }
        content.pivotY = when (corner) {
            FloatingCorner.TopLeft, FloatingCorner.TopRight -> origin.height.toFloat()
            FloatingCorner.BottomLeft, FloatingCorner.BottomRight -> 0f
        }
        content.scaleX = 1f
        content.scaleY = 1f
        content.layoutParams = params
    }

    private fun settleContent() {
        val frame = root ?: return
        val content = contentView ?: return
        val manager = windowManager ?: return
        val layout = frame.layoutParams as? WindowManager.LayoutParams ?: return
        val params = content.layoutParams as? FrameLayout.LayoutParams ?: return
        if (params.width == FrameLayout.LayoutParams.MATCH_PARENT) return
        val originWidth = params.width
        val originHeight = params.height
        val scale = content.scaleX
        val left = layout.x + params.leftMargin + content.pivotX * (1f - scale)
        val top = layout.y + params.topMargin + content.pivotY * (1f - scale)
        val width = (originWidth * scale).roundToInt().coerceAtLeast(1)
        val height = (originHeight * scale).roundToInt().coerceAtLeast(1)
        params.width = FrameLayout.LayoutParams.MATCH_PARENT
        params.height = FrameLayout.LayoutParams.MATCH_PARENT
        params.leftMargin = 0
        params.topMargin = 0
        content.scaleX = 1f
        content.scaleY = 1f
        content.translationX = 0f
        content.translationY = 0f
        content.layoutParams = params
        val (screenWidth, screenHeight) = screenSize(manager)
        val fitted = fitFloatingFrame(
            FloatingFrame(left.roundToInt(), top.roundToInt(), width, height),
            screenWidth,
            screenHeight,
        )
        layout.x = fitted.x
        layout.y = fitted.y
        layout.width = fitted.width
        layout.height = fitted.height
        manager.updateViewLayout(frame, layout)
        rememberFrame(layout)
    }

    private fun windowRatio(layout: WindowManager.LayoutParams): Float {
        if (videoWidth > 0 && videoHeight > 0) {
            return (videoWidth.toFloat() / videoHeight).coerceIn(100f / 239f, 239f / 100f)
        }
        if (layout.height > 0) return layout.width.toFloat() / layout.height
        return 16f / 9f
    }

    private fun setControlsVisible(visible: Boolean) {
        controlsVisible = visible
        val visibility = if (visible) View.VISIBLE else View.GONE
        transport?.visibility = visibility
        topActions?.visibility = visibility
        val frame = root ?: return
        frame.removeCallbacks(hideControls)
        if (visible) frame.postDelayed(hideControls, CONTROLS_HIDE_MS)
    }

    private fun scheduleHide(frame: FrameLayout) {
        if (!controlsVisible) return
        frame.removeCallbacks(hideControls)
        frame.postDelayed(hideControls, CONTROLS_HIDE_MS)
    }

    private fun cancelPendingTap(frame: FrameLayout?) {
        val task = pendingTap ?: return
        frame?.removeCallbacks(task)
        pendingTap = null
    }

    private fun syncTransport() {
        val player = PlayerSession.current()
        val index = player?.currentMediaItemIndex ?: 0
        playing = player != null && showsPauseIcon(player.playWhenReady, player.playbackState)
        hasPrevious = player != null && index > 0
        hasNext = player?.hasNextMediaItem() == true
    }

    private fun rememberFrame(layout: WindowManager.LayoutParams) {
        savedX = layout.x
        savedY = layout.y
        savedWidth = layout.width
        savedHeight = layout.height
    }

    private fun openApp(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(PlaybackMediaService.EXTRA_OPEN_PLAYER, true)
        }
        context.startActivity(intent)
    }

    private fun ensureOverlayOwner(): OverlayComposeOwner {
        overlayOwner?.let { return it }
        return OverlayComposeOwner().also {
            it.start()
            overlayOwner = it
        }
    }

    private fun releaseOverlayOwner() {
        overlayOwner?.stop()
        overlayOwner = null
    }

    private fun floatingCompose(
        context: Context,
        owner: OverlayComposeOwner,
        content: @Composable () -> Unit,
    ): ComposeView {
        return ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(owner)
            setContent(content)
            visibility = View.GONE
        }
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    @Suppress("DEPRECATION")
    private fun screenSize(windowManager: WindowManager): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return bounds.width() to bounds.height()
        }
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return metrics.widthPixels to metrics.heightPixels
    }

    private class OverlayComposeOwner :
        LifecycleOwner,
        SavedStateRegistryOwner,
        ViewModelStoreOwner {
        private val registry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)
        private val models = ViewModelStore()

        override val lifecycle: Lifecycle
            get() = registry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        override val viewModelStore: ViewModelStore
            get() = models

        fun start() {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun stop() {
            if (registry.currentState == Lifecycle.State.DESTROYED) return
            registry.currentState = Lifecycle.State.DESTROYED
            models.clear()
        }
    }
}
