package com.example.turntbl01

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import android.Manifest
import android.Manifest.*
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.ParcelUuid
import android.util.Log
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import androidx.preference.PreferenceManager
import java.nio.ByteBuffer
import java.nio.ByteBuffer.*
import java.nio.ByteOrder
import java.util.UUID


class MainActivity : ComponentActivity() {
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    private val bluetoothLeScanner: BluetoothLeScanner? = bluetoothAdapter?.bluetoothLeScanner
    private var scanning = false
    private val handler = Handler()

    private val SCAN_PERIOD: Long = 10000
    private val PERMISSION_REQUEST_CODE = 1

    private val SERVICE_NAME = "XIAOESP32C6_TURNTBL"

    private var devAddr = ""
    private var myGatt: BluetoothGatt? = null
    private var myChara: BluetoothGattCharacteristic? = null

    private val uuidService = "4fafc201-1fb5-459e-8fcc-c5c9c331914b"
    private val uuidCharSwitch = "beb5483e-36e1-4688-b7f5-ea07361b26a8"
    private val serviceUUID = UUID.fromString(uuidService)
    private val characteristicUUID = UUID.fromString(uuidCharSwitch)
    // private val charaUuidIMU = UUID.fromString(uuidCharIMU)

    val on: ByteArray = byteArrayOf(0x01)
    val off: ByteArray = byteArrayOf(0x00)
    val right: ByteArray = byteArrayOf(0x02)
    val left: ByteArray = byteArrayOf(0x03)

    private var value: ByteArray = on

    private var speed: Int = 100
    var serviceUuids: List<ParcelUuid?>? = null

    private lateinit var textViewStatus: TextView
    private lateinit var textViewY: TextView
    private lateinit var textViewZ: TextView
    private lateinit var buttonOn: Button
    private lateinit var buttonOff: Button
    private lateinit var buttonScan: Button
    private lateinit var buttonRight: Button
    private lateinit var buttonLeft: Button
    private lateinit var buttonConfig: Button

    private lateinit var seekBarSpeed: SeekBar

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Text
        textViewStatus = findViewById(R.id.status_text_view)
        textViewY = findViewById(R.id.y_text_view)
        textViewZ = findViewById(R.id.z_text_view)

        // Buttons
        buttonScan = findViewById(R.id.scan_button)
        buttonScan.setOnClickListener{
            onScan()
        }
        buttonOn = findViewById(R.id.on_button)
        buttonOn.setOnClickListener{
            ledOn()
        }
        buttonOff = findViewById(R.id.off_button)
        buttonOff.setOnClickListener{
            ledOff()
        }
        buttonRight = findViewById(R.id.right_button)
        buttonRight.setOnClickListener{
            doCmdRight()
        }
        buttonLeft = findViewById(R.id.left_button)
        buttonLeft.setOnClickListener{
            doCmdLeft()
        }

        // SeekBar
        seekBarSpeed = findViewById(R.id.speed_seekbar)
        seekBarSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                speed = progress
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                // Action when user starts dragging
            }

            @RequiresPermission(permission.BLUETOOTH_CONNECT)
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                doCmdSpeedChanged(speed)
            }
        })

        val pref = PreferenceManager.getDefaultSharedPreferences(this)
        val msg = """
            Name: ${pref.getString("edittext_name", "who")}
        """.trimIndent()
        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()

        findViewById<Button>(R.id.config_button).setOnClickListener {
            startActivity(Intent(this@MainActivity, MyConfigActivity::class.java))
        }

        onScan()
    }

    private fun scanLeDevice() {
        textViewStatus.text = "scanLeDevice..."
        if (ActivityCompat.checkSelfPermission(
                this,
                permission.BLUETOOTH_SCAN
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // needs to add BLUETOOTH_ADVERTISE
            ActivityCompat.requestPermissions(  this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, permission.BLUETOOTH_CONNECT, permission.BLUETOOTH_SCAN, permission.BLUETOOTH_ADVERTISE),
                PERMISSION_REQUEST_CODE)
            return
        }
        bluetoothLeScanner?.let { scanner ->
            if (!scanning) { // Stops scanning after a pre-defined scan period.
                handler.postDelayed({
                    scanning = false
                    scanner.stopScan(leScanCallback)
                    println("stopScan")
                }, SCAN_PERIOD)
                scanning = true
                scanner.startScan(leScanCallback)
                println("startScan")
            } else {
                scanning = false
                scanner.stopScan(leScanCallback)
                println("stopScan")
            }
        }
    }

    private val leScanCallback: ScanCallback = object : ScanCallback() {
        @RequiresPermission(permission.BLUETOOTH_CONNECT)
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            super.onScanResult(callbackType, result)

            textViewStatus.text = "onScanResult..."
            if(result.scanRecord?.deviceName == SERVICE_NAME){
                //result.device.connectGatt(this, false, mGattCallback)
                devAddr = result.device.address
                serviceUuids = result.scanRecord?.serviceUuids
                myGatt = result.device.connectGatt(applicationContext, false, bluetoothGattCallback)
                textViewZ.text = "myGatt available now!"
            }
        }
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun onScan(){
        scanLeDevice()
    }

    private val bluetoothGattCallback = object : BluetoothGattCallback() {
        @RequiresPermission(permission.BLUETOOTH_CONNECT)
        override fun onConnectionStateChange(gatt: BluetoothGatt?, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                // successfully connected to the GATT Server
                textViewStatus.text = "Connected on ConnectionStateChange..."
                gatt?.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                // disconnected from the GATT Server
                textViewStatus.text = "Disconnected on ConnectionStateChange..."
            }
        }
        @RequiresPermission(permission.BLUETOOTH_CONNECT)
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int){
            if (status == BluetoothGatt.GATT_SUCCESS) {
                textViewStatus.text = "onServicesDiscovered..."
                val service: BluetoothGattService ?= gatt?.getService(serviceUUID)
                myChara = service?.getCharacteristic(characteristicUUID)
                textViewZ.text = "myChara available now!"
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            super.onCharacteristicChanged(gatt, characteristic, value)
            val intBuffer = wrap(value)
                .order(ByteOrder.LITTLE_ENDIAN) // Set the byte order (BIG_ENDIAN or LITTLE_ENDIAN)
                .asIntBuffer()    // Get a view of the bytes as an IntBuffer
            val x = intBuffer?.get(0)
            Log.i("Tag", "X is $x.")
        }

        @RequiresPermission(permission.BLUETOOTH_CONNECT)
        override fun onCharacteristicRead(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray, // Use this for Android 13+
            status: Int
        ) {
            super.onCharacteristicRead(gatt, characteristic, value, status)
            if (status == BluetoothGatt.GATT_SUCCESS) {
                Log.d("onCharacteristicRead2", "Read value: $value")
                if(characteristic.uuid == characteristicUUID){
                    Log.d("bb", "Read value: switch....")
                }
                gatt.readCharacteristic(characteristic)
            }
        }

        // Monitor success or failure for writing data
        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int) {

        }
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun ledOn(){
        sendLedCommand(on)
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun ledOff(){
        sendLedCommand(off)
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun doCmdRight(){
        sendLedCommand(right)
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun doCmdLeft(){
        sendLedCommand(left)
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    fun doCmdSpeedChanged(data :Int){
        Log.d("doCmdSpeedChanged", "Progress: $data")
        val bytes = byteArrayOf(0x04) + ByteBuffer.allocate(4).putInt(data).array()
        //val bytes = byteArrayOf(0x04) + ByteBuffer.allocate(2).putShort(data).array()
        sendLedCommand(bytes)
    }

    @RequiresPermission(permission.BLUETOOTH_CONNECT)
    private fun sendLedCommand(data: ByteArray) {
        if(myGatt == null){
            textViewStatus.text= "bluetoothGatt is null!"
        }
        val gatt = myGatt ?: return
        if(myChara == null){
            textViewStatus.text= "switchCharacteristic is null!"
        }
        val chara = myChara ?: return
        val r = gatt.writeCharacteristic(chara, data, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        Log.d("sendLedCommand", "Return: $r")
    }
}
