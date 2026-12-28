package th.ledstudio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class MainActivity : ComponentActivity() {

    private var bluetoothAdapter: BluetoothAdapter? = null
    private var bluetoothGatt: BluetoothGatt? = null
    private var targetCharacteristic: BluetoothGattCharacteristic? = null
    private val bleWriteMutex = Mutex()

    private val isConnectedState = mutableStateOf(false)
    private val connectedDeviceName = mutableStateOf("ยังไม่ได้เชื่อมต่อ")
    private val targetUuidString = mutableStateOf("รอการเชื่อมต่อ...")
    private val statusLogState = mutableStateOf("พร้อมเชื่อมต่อ TR2310")

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            startBleScan()
        } else {
            Toast.makeText(this, "กรุณาอนุญาตสิทธิ์บลูทูธเพื่อใช้งาน", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = bluetoothManager.adapter

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF121212)
                ) {
                    MainScreen(
                        isConnected = isConnectedState.value,
                        deviceName = connectedDeviceName.value,
                        uuidText = targetUuidString.value,
                        statusLog = statusLogState.value,
                        onScanAndConnect = { checkPermissionsAndScan() },
                        onSendText = { text, colorHex -> sendTextToPanel(text, colorHex) },
                        onSendPresetAnimation = { animIndex -> sendAnimationIndex(animIndex) }
                    )
                }
            }
        }
    }

    private fun checkPermissionsAndScan() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        val allGranted = permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }

        if (allGranted) {
            startBleScan()
        } else {
            requestPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null) {
            statusLogState.value = "กรุณาเปิดบลูทูธบนโทรศัพท์"
            return
        }

        statusLogState.value = "กำลังค้นหาบอร์ด TR2310..."

        val scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                val device = result?.device ?: return
                val name = device.name ?: "Unknown"

                if (name.contains("LED", ignoreCase = true) || 
                    name.contains("TR2310", ignoreCase = true) ||
                    name.contains("Pixel", ignoreCase = true) ||
                    name.contains("Color", ignoreCase = true)
                ) {
                    scanner.stopScan(this)
                    statusLogState.value = "พบบอร์ด: $name กำลังเชื่อมต่อ..."
                    connectToDevice(device)
                }
            }

            override fun onScanFailed(errorCode: Int) {
                statusLogState.value = "ค้นหาล้มเหลว (Code: $errorCode)"
            }
        }

        scanner.startScan(scanCallback)
    }

    @SuppressLint("MissingPermission")
    private fun connectToDevice(device: BluetoothDevice) {
        bluetoothGatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    isConnectedState.value = true
                    connectedDeviceName.value = device.name ?: "TR2310 Board"
                    statusLogState.value = "เชื่อมต่อสำเร็จ! กำลังค้นหาช่องทางส่งข้อมูล..."
                    gatt?.requestMtu(512)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    isConnectedState.value = false
                    connectedDeviceName.value = "หลุดการเชื่อมต่อ"
                    statusLogState.value = "การเชื่อมต่อขาดหาย"
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt?, mtu: Int, status: Int) {
                gatt?.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt?, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && gatt != null) {
                    for (service in gatt.services) {
                        for (characteristic in service.characteristics) {
                            val props = characteristic.properties
                            if ((props and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) ||
                                (props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
                            ) {
                                targetCharacteristic = characteristic
                                targetUuidString.value = characteristic.uuid.toString()
                                statusLogState.value = "พร้อมส่งข้อมูลไปยังแผง LED"
                                return
                            }
                        }
                    }
                }
            }
        })
    }

    private fun sendTextToPanel(text: String, colorHex: String) {
        val gatt = bluetoothGatt ?: return
        val char = targetCharacteristic ?: return

        CoroutineScope(Dispatchers.IO).launch {
            bleWriteMutex.withLock {
                val textBytes = text.toByteArray(Charsets.UTF_8)
                val header = byteArrayOf(
                    0xAA.toByte(), 0x55.toByte(),
                    0x01.toByte(),
                    textBytes.size.toByte()
                )
                val packet = header + textBytes
                writeChunkedData(gatt, char, packet)
                statusLogState.value = "ส่งข้อความ: '$text' เรียบร้อย"
            }
        }
    }

    private fun sendAnimationIndex(index: Int) {
        val gatt = bluetoothGatt ?: return
        val char = targetCharacteristic ?: return

        CoroutineScope(Dispatchers.IO).launch {
            bleWriteMutex.withLock {
                val packet = byteArrayOf(
                    0xAA.toByte(), 0x55.toByte(),
                    0x02.toByte(),
                    index.toByte(),
                    0x00.toByte()
                )
                writeChunkedData(gatt, char, packet)
                statusLogState.value = "ส่งแอนิเมชันลำดับที่: $index สำเร็จ"
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun writeChunkedData(
        gatt: BluetoothGatt,
        char: BluetoothGattCharacteristic,
        data: ByteArray
    ) {
        val chunkSize = 20
        var offset = 0
        while (offset < data.size) {
            val end = (offset + chunkSize).coerceAtMost(data.size)
            val chunk = data.copyOfRange(offset, end)
            char.value = chunk
            char.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            gatt.writeCharacteristic(char)
            delay(25)
            offset += chunkSize
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            bluetoothGatt?.close()
        } catch (_: Exception) {}
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    isConnected: Boolean,
    deviceName: String,
    uuidText: String,
    statusLog: String,
    onScanAndConnect: () -> Unit,
    onSendText: (String, String) -> Unit,
    onSendPresetAnimation: (Int) -> Unit
) {
    var inputText by remember { mutableStateOf("HELLO LED") }
    val categories = listOf("แอนิเมชันรถยนต์", "ป้ายจราจร", "เทศกาล", "สร้างสรรค์")
    var selectedCategory by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("LED Studio TR2310 (64x20)", color = Color.White, fontWeight = FontWeight.Bold)
