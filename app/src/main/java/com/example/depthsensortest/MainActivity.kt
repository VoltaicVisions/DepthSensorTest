package com.example.depthsensortest

import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button          // NEW
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

// XR Compose
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.platform.LocalSpatialConfiguration
import androidx.xr.compose.spatial.ContentEdge
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.MovePolicy
import androidx.xr.compose.subspace.ResizePolicy
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SpatialRoundedCornerShape
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import androidx.xr.compose.unit.DpVolumeSize

// Depth via ARCore for Jetpack XR
import androidx.xr.arcore.DepthMap
import androidx.xr.runtime.Config
import androidx.xr.runtime.SessionConfigureSuccess

import com.example.depthsensortest.ui.theme.DepthSensorTestTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.util.Locale

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestSceneUnderstandingPermissionIfNeeded()

        setContent {
            DepthSensorTestTheme {
                val spatialConfiguration = LocalSpatialConfiguration.current
                if (LocalSpatialCapabilities.current.isSpatialUiEnabled) {
                    Subspace {
                        MySpatialContent(
                            onRequestHomeSpaceMode = spatialConfiguration::requestHomeSpaceMode
                        )
                    }
                } else {
                    My2DContent(onRequestFullSpaceMode = spatialConfiguration::requestFullSpaceMode)
                }
            }
        }
    }

    private fun requestSceneUnderstandingPermissionIfNeeded() {
        // literal string is the safest on current SDKs
        val permission = "android.permission.SCENE_UNDERSTANDING_FINE"
        if (ContextCompat.checkSelfPermission(this, permission)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(permission), 1001)
        }
    }
}

@SuppressLint("RestrictedApi")
@Composable
fun MySpatialContent(onRequestHomeSpaceMode: () -> Unit) {
    val session = LocalSession.current
    val distanceText = remember { mutableStateOf("--") }

    // Enable depth once when the session is ready
    LaunchedEffect(session) {
        session ?: return@LaunchedEffect
        val newConfig = session.config.copy(
            depthEstimation = Config.DepthEstimationMode.SMOOTH_ONLY
        )
        when (session.configure(newConfig)) {
            is SessionConfigureSuccess -> Unit
            else -> distanceText.value = "Depth unavailable"
        }
    }

    // Poll depth ~20 Hz
    LaunchedEffect(session) {
        session ?: return@LaunchedEffect
        while (isActive) {
            val dm = DepthMap.left(session) ?: DepthMap.mono(session)
            val meters = dm?.let { sampleCenterDepthMeters(it) }
            distanceText.value = if (meters != null && meters.isFinite() && meters > 0f)
                String.format(Locale.US, "%.2f m", meters) else "—"
            delay(50)
        }
    }

    SpatialPanel(
        modifier = SubspaceModifier
            .width(1280.dp)
            .height(800.dp),
        dragPolicy = MovePolicy(
            isEnabled = true,
            isStickyPose = false,
            shouldScaleWithDistance = true
        ),
        resizePolicy = ResizePolicy(
            isEnabled = true,
            minimumSize = DpVolumeSize(320.dp, 200.dp, 10.dp),
            maximumSize = DpVolumeSize(1920.dp, 1200.dp, 100.dp)
        )
    ) {
        Surface {
            Box(Modifier.fillMaxSize()) {
                Text(
                    text = "Distance: ${distanceText.value}",
                    fontSize = 28.sp,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 16.dp)
                )
                Box(                          // <- the MVP red square
                    modifier = Modifier
                        .size(60.dp)
                        .background(Color.Red)
                        .align(Alignment.Center)
                )
            }
        }
        Orbiter(
            position = ContentEdge.Top,
            offset = 20.dp,
            alignment = Alignment.End,
            shape = SpatialRoundedCornerShape(androidx.compose.foundation.shape.CornerSize(28.dp))
        ) {
            HomeSpaceModeIconButton(
                onClick = onRequestHomeSpaceMode,
                modifier = Modifier.size(56.dp)
            )
        }
    }
}

@SuppressLint("RestrictedApi")
@Composable
fun My2DContent(onRequestFullSpaceMode: () -> Unit) {
    // NEW: Auto‑request Full Space when the 2D view shows up
    LaunchedEffect(Unit) {
        onRequestFullSpaceMode()
    }

    Surface {
        Column(                               // NEW: big manual fallback button
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = stringResource(R.string.hello_android_xr))
            Button(
                onClick = onRequestFullSpaceMode,
                modifier = Modifier.align(Alignment.End)
            ) { Text("Enter Full Space") }
        }
    }
}

/** Center-of-view depth in meters via DepthMap.State buffers. */
private fun sampleCenterDepthMeters(dm: DepthMap): Float? {
    val state = dm.state.value
    val w = state.width
    val h = state.height
    if (w <= 0 || h <= 0) return null

    val depthBuf: FloatBuffer = (state.smoothDepthMap ?: state.rawDepthMap) ?: return null
    val confBuf: ByteBuffer? = state.smoothConfidenceMap ?: state.rawConfidenceMap

    val depth = depthBuf.duplicate()
    val conf = confBuf?.duplicate()

    val cx = w / 2
    val cy = h / 2

    var sum = 0f
    var count = 0
    for (dy in -1..1) for (dx in -1..1) {
        val x = (cx + dx).coerceIn(0, w - 1)
        val y = (cy + dy).coerceIn(0, h - 1)
        val idx = y * w + x
        val meters = depth.get(idx)
        val c = conf?.get(idx)?.toInt()?.and(0xFF) ?: 255
        if (meters.isFinite() && meters > 0f && c >= 128) {
            sum += meters
            count++
        }
    }
    return if (count > 0) sum / count else null
}

@Composable
fun FullSpaceModeIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            painter = painterResource(id = R.drawable.ic_full_space_mode_switch),
            contentDescription = stringResource(R.string.switch_to_full_space_mode)
        )
    }
}

@Composable
fun HomeSpaceModeIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(onClick = onClick, modifier = modifier) {
        Icon(
            painter = painterResource(id = R.drawable.ic_home_space_mode_switch),
            contentDescription = stringResource(R.string.switch_to_home_space_mode)
        )
    }
}

@PreviewLightDark
@Composable
fun My2dContentPreview() {
    DepthSensorTestTheme { My2DContent(onRequestFullSpaceMode = {}) }
}

@Preview(showBackground = true)
@Composable
fun FullSpaceModeButtonPreview() {
    DepthSensorTestTheme { FullSpaceModeIconButton(onClick = {}) }
}

@PreviewLightDark
@Composable
fun HomeSpaceModeButtonPreview() {
    DepthSensorTestTheme { HomeSpaceModeIconButton(onClick = {}) }
}
