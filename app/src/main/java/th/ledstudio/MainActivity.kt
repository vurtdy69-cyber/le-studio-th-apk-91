package th.ledstudio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==========================================
// 1. Data Models & Constants
// ==========================================
data class DiscoveredDevice(val name: String, val address: String, val device: BluetoothDevice)
data class LedDimension(val cols: Int, val rows: Int, val label: String)
data class MenuItem(val label: String, val iconText: String, val screenId: String)
data class ProgramItem(val id: Long, val text: String, val color: Color, val isChecked: Boolean = true)
data class PixelArtAsset(val pattern: List<String>, val palette: Map<Char, Color>)
data class AnimationFrame(val pattern: List<String>, val palette: Map<Char, Color>)

data class AnimatedGalleryAsset(
    val id: String,
    val category: String,
    val label: String,
    val frames: List<AnimationFrame>,
    val delayMs: Long = 180L
)

data class GalleryItem(
    val id: String,
    val category: String,
    val label: String,
    val text: String,
    val color: Color,
    val language: LedLanguage = LedLanguage.ENGLISH,
    val icon: String = "",
    val flagStripes: List<Color>? = null,
    val pixelArt: PixelArtAsset? = null
)

val SupportedDimensions = listOf(
    LedDimension(16, 16, "16×16 (สี่เหลี่ยม)"),
    LedDimension(32, 16, "32×16 (ป้ายมินิ)"),
    LedDimension(64, 16, "64×16 (ป้ายยาวมาตรฐาน)"),
    LedDimension(64, 20, "64×20 (บอร์ด TR2310 ของคุณ)"),
    LedDimension(64, 32, "64×32 (ป้าย 2:1)"),
    LedDimension(96, 20, "96×20 (ป้ายยาวพิเศษ)"),
    LedDimension(128, 32, "128×32 (ป้ายบิ๊กไซส์)")
)

enum class LedLanguage(val displayName: String, val code: Byte) {
    THAI("ภาษาไทย", 0x01),
    ENGLISH("English", 0x02),
    CHINESE("中文", 0x03),
    JAPANESE("日本語", 0x04)
}

enum class BoardScaleMode { FIT_CENTER, STRETCH_FULL }

enum class MotionStyle {
    CHASE_RIGHT, CHASE_LEFT, PULSE_CENTER, WAVE, EQUALIZER,
    SPARKLE, BLINK_ALT, SIREN_SPLIT, SCANNER, EXPAND_RING
}

val PresetColors = listOf(
    Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFFACC15),
    Color(0xFF22C55E), Color(0xFF38BDF8), Color(0xF
