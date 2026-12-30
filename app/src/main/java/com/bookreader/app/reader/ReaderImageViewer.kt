package com.bookreader.app.reader

import android.os.Build
import android.view.WindowManager
import android.webkit.JavascriptInterface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.bookreader.app.R
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.ZoomableContentLocation
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable

/** Name of [ImageLongPressBridge] in the pages' JavaScript */
internal const val IMAGE_BRIDGE = "BookReaderImages"

/**
 * Installed into each page (once per document): a long press on an illustration opens it instead of the system's long-press behavior.
 * Readium doesn't report long presses, but the web view fires `contextmenu` for them.
 * An <svg> wrapping an <image> (common in light novel EPUBs) opens the image it references;
 * small inline images (rare characters, ornaments) and vector-only SVGs keep the normal long press
 */
internal val IMAGE_LONG_PRESS_SCRIPT = """
    (function () {
        if (window.__bookReaderImages || !window.$IMAGE_BRIDGE) return;
        window.__bookReaderImages = true;
        document.addEventListener('contextmenu', function (event) {
            var element = event.target && event.target.closest ? event.target.closest('img, image, svg') : null;
            if (!element) return;
            var image = element.localName === 'svg' ? element.querySelector('image') : element;
            var src = image && (image.getAttribute('src') || image.getAttribute('href') ||
                image.getAttributeNS('http://www.w3.org/1999/xlink', 'href'));
            if (!src) return;
            var rect = element.getBoundingClientRect();
            if (rect.width < $MIN_IMAGE_SIZE && rect.height < $MIN_IMAGE_SIZE) return;
            event.preventDefault();
            window.getSelection().removeAllRanges();
            $IMAGE_BRIDGE.open(new URL(src, document.baseURI).href);
        }, true);
    })();
""".trimIndent()

/** Images smaller than this on the page (CSS px, both sides) are treated as part of the text */
private const val MIN_IMAGE_SIZE = 48

/** Receives long-pressed images from [IMAGE_LONG_PRESS_SCRIPT]; called on the web view's JavaBridge thread */
internal class ImageLongPressBridge(private val onImage: (src: String) -> Unit) {
    @JavascriptInterface
    fun open(src: String) = onImage(src)
}

private const val DOUBLE_TAP_SCALE = 2.5f
private const val MAX_SCALE = 5f

/** Zoom state configured for full-screen illustrations */
@Composable
internal fun rememberImageZoomState(): ZoomableState =
    rememberZoomableState(ZoomSpec(maxZoomFactor = MAX_SCALE))

/**
 * Full-screen illustration on black: pinch or double-tap to zoom, drag to pan while zoomed, tap or back to close
 */
@Composable
internal fun ImageViewer(image: ImageBitmap, onDismiss: () -> Unit) {
    FullScreenDialog(onDismiss) {
        ZoomableImage(image, onTap = onDismiss, modifier = Modifier.fillMaxSize())
    }
}

/** A dialog covering the whole screen on black, cutout included, with the system bars hidden (a swipe from the edge shows them briefly) */
@Composable
internal fun FullScreenDialog(onDismiss: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window ?: return@LaunchedEffect
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black)) { content() }
    }
}

/**
 * An image fitted to its box: pinch or double-tap to zoom, drag to pan while zoomed, tap for [onTap].
 * Powered by telephoto so unzoomed swipes and panning past the image's edge hand off cleanly to an enclosing pager
 */
@Composable
internal fun ZoomableImage(
    image: ImageBitmap,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    state: ZoomableState = rememberImageZoomState(),
) {
    val context = LocalContext.current
    state.setContentLocation(
        ZoomableContentLocation.scaledInsideAndCenterAligned(Size(image.width.toFloat(), image.height.toFloat())),
    )
    Image(
        image,
        contentDescription = context.getString(R.string.illustration),
        contentScale = ContentScale.Inside,
        modifier = modifier.zoomable(
            state = state,
            onClick = { onTap() },
            onDoubleClick = DoubleClickToZoomListener.cycle(DOUBLE_TAP_SCALE),
        ),
    )
}
