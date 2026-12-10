package com.tablemi.flutter_bluetooth_basic;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Vector;

import io.flutter.embedding.engine.plugins.FlutterPlugin;
import io.flutter.embedding.engine.plugins.activity.ActivityAware;
import io.flutter.embedding.engine.plugins.activity.ActivityPluginBinding;
import io.flutter.plugin.common.BinaryMessenger;
import io.flutter.plugin.common.EventChannel;
import io.flutter.plugin.common.EventChannel.EventSink;
import io.flutter.plugin.common.EventChannel.StreamHandler;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import io.flutter.plugin.common.MethodChannel.MethodCallHandler;
import io.flutter.plugin.common.MethodChannel.Result;
import io.flutter.plugin.common.PluginRegistry.ActivityResultListener;
//import io.flutter.plugin.common.PluginRegistry.Registrar;
import io.flutter.plugin.common.PluginRegistry.RequestPermissionsResultListener;

/**
 * FlutterBluetoothBasicPlugin
 */
public class FlutterBluetoothBasicPlugin implements FlutterPlugin, MethodCallHandler, ActivityAware, ActivityResultListener, RequestPermissionsResultListener {
    private static final String TAG = "BluetoothBasicPlugin";
    private final int id = 0;
    private ThreadPool threadPool;
    private static final int REQUEST_COARSE_LOCATION_PERMISSIONS = 1451;
    private static final int REQUEST_ENABLE_BLUETOOTH = 1452;
    private static final String NAMESPACE = "flutter_bluetooth_basic";
    private Activity activity;
    private MethodChannel channel;
    private EventChannel stateChannel;
    private BluetoothAdapter bluetoothAdapter;
    private ActivityPluginBinding activityPluginBinding;

    // A system dialog (Bluetooth enable / runtime permission) answers through a single
    // callback, but Dart can ask again before the first answer arrives (double tap, two
    // screens). Keep every waiting caller so all of them are completed, and so a result
    // that arrives with nobody waiting (e.g. after process death) is ignored, not an NPE.
    private final List<Result> pendingEnableResults = new ArrayList<>();
    private final List<Result> pendingPermissionResults = new ArrayList<>();

    private boolean supportBluetoothLE;

    private static Context context;

    // plugin should still contain the static registerWith() method to remain compatible with apps
    // that don’t use the v2 Android embedding.
    // public static void registerWith(Registrar registrar) {
    //     FlutterBluetoothBasicPlugin instance = new FlutterBluetoothBasicPlugin();
    //     instance.createChannel(registrar.messenger());
    //     registrar.addActivityResultListener(instance);
    //     registrar.addRequestPermissionsResultListener(instance);
    // }

    @Override
    public void onMethodCall(@NonNull MethodCall call, @NonNull Result result) {
        context = activity.getApplicationContext();

        if (bluetoothAdapter == null && !"isAvailable".equals(call.method)) {
            result.error("bluetooth_unavailable", "Bluetooth is unavailable", null);
            return;
        }

        final Map<String, Object> args = call.arguments();

        switch (call.method) {
            case "state":
                state(result);
                break;
            case "isAvailable":
                result.success(bluetoothAdapter != null);
                break;
            case "isOn":
                result.success(bluetoothAdapter.isEnabled());
                break;
            case "isConnected":
                result.success(threadPool != null);
                break;
            case "startScan":
                startScan(result);
                break;
            case "stopScan":
                stopScan();
                result.success(null);
                break;
            case "connect":
                connect(result, args);
                break;
            case "connectUSB":
                connectUSB(result);
                break;
            case "disconnect":
                result.success(disconnect());
                break;
            case "destroy":
                result.success(destroy());
                break;
            case "writeData":
                writeData(result, args);
                break;
            case "enablePermission":
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (ContextCompat.checkSelfPermission(activity,
                            Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(activity,
                                    Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(activity,
                                    Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(activity,
                                    Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {

                        final boolean requestNeeded = pendingPermissionResults.isEmpty();
                        pendingPermissionResults.add(result);
                        if (requestNeeded) {
                            ActivityCompat.requestPermissions(
                                    activity,
                                    new String[]{
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.BLUETOOTH_SCAN,
                                            Manifest.permission.BLUETOOTH_CONNECT,
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                    },
                                    REQUEST_COARSE_LOCATION_PERMISSIONS
                            );
                        }
                        break;
                    }
                } else {
                    if (ContextCompat.checkSelfPermission(activity,
                            Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(activity,
                                    Manifest.permission.BLUETOOTH_ADMIN) != PackageManager.PERMISSION_GRANTED ||
                            ContextCompat.checkSelfPermission(activity,
                                    Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {

                        final boolean requestNeeded = pendingPermissionResults.isEmpty();
                        pendingPermissionResults.add(result);
                        if (requestNeeded) {
                            ActivityCompat.requestPermissions(
                                    activity,
                                    new String[]{
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                            Manifest.permission.BLUETOOTH_ADMIN,
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                    },
                                    REQUEST_COARSE_LOCATION_PERMISSIONS
                            );
                        }
                        break;
                    }
                }
                result.success(true);
                break;
            case "enableBluetooth":
                if (!bluetoothAdapter.isEnabled()) {
                    final boolean startNeeded = pendingEnableResults.isEmpty();
                    pendingEnableResults.add(result);
                    if (startNeeded) {
                        try {
                            Intent enableBtIntent1 = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
                            activity.startActivityForResult(enableBtIntent1, REQUEST_ENABLE_BLUETOOTH, null);
                        } catch (RuntimeException e) {
                            final List<Result> failed = new ArrayList<>(pendingEnableResults);
                            pendingEnableResults.clear();
                            for (Result r : failed) {
                                r.error("bluetooth_enable_failed", e.getMessage(), null);
                            }
                        }
                    }
                    break;
                }
                result.success(true);
                break;
            case "checkSupportBLE":
                if (activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
                    supportBluetoothLE = true;
                    result.success(true);
                    break;
                } else {
                    supportBluetoothLE = false;
                    result.success(false);
                    break;
                }
//                result.error("check_failed", "check support for bluetoothLE fail", null);
//                break;
            case "getBondedDevice":
                getBondedDevice(result);
                break;
            default:
                result.notImplemented();
                break;
        }
    }

    @Override
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_ENABLE_BLUETOOTH) {
            final List<Result> waiting = new ArrayList<>(pendingEnableResults);
            pendingEnableResults.clear();
            for (Result r : waiting) {
                if (resultCode == Activity.RESULT_OK) {
                    r.success(true);
                } else {
                    r.error("bluetooth_disable", "User did NOT enabled Bluetooth", null);
                }
            }
            return true;
        }
        return false;
    }

    private void state(Result result) {
        try {
            switch (bluetoothAdapter.getState()) {
                case BluetoothAdapter.STATE_OFF:
                    result.success(BluetoothAdapter.STATE_OFF);
                    break;
                case BluetoothAdapter.STATE_ON:
                    result.success(BluetoothAdapter.STATE_ON);
                    break;
                case BluetoothAdapter.STATE_TURNING_OFF:
                    result.success(BluetoothAdapter.STATE_TURNING_OFF);
                    break;
                case BluetoothAdapter.STATE_TURNING_ON:
                    result.success(BluetoothAdapter.STATE_TURNING_ON);
                    break;
                default:
                    result.success(0);
                    break;
            }
        } catch (SecurityException e) {
            result.error("invalid_argument", "Argument 'address' not found", null);
        }
    }

    private void startScan(Result result) {
        Log.d(TAG, "start scan ");

        try {
            startScan();
            result.success(null);
        } catch (Exception e) {
            result.error("start_scan", e.getMessage(), null);
        }
    }

    private void getBondedDevice(Result result) {
        final List<Object> deviceResultMap = new ArrayList<>();
        Set<BluetoothDevice> pairedDevices = bluetoothAdapter.getBondedDevices();

        if (pairedDevices.size() > 0) {
            for (BluetoothDevice device : pairedDevices) {
                final Map<String, Object> ret = new HashMap<>();
                ret.put("address", device.getAddress());
                ret.put("name", device.getName());
                ret.put("type", device.getType());

                deviceResultMap.add(ret);
            }
        }

        result.success(deviceResultMap);
    }

    private void invokeMethodUIThread(final String name, final BluetoothDevice device) {
        final Map<String, Object> ret = new HashMap<>();
        ret.put("address", device.getAddress());
        ret.put("name", device.getName());
        ret.put("type", device.getType());

        activity.runOnUiThread(() -> channel.invokeMethod(name, ret));
    }

    private final ScanCallback mScanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int callbackType, ScanResult result) {
            BluetoothDevice device = result.getDevice();
            if (device != null && device.getName() != null) {
                invokeMethodUIThread("ScanResult", device);
            }
        }
    };

    private void startScan() throws IllegalStateException {
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner == null) {
            throw new IllegalStateException("getBluetoothLeScanner() is null. Is the Adapter on?");
        } else {
            // 0:lowPower 1:balanced 2:lowLatency -1:opportunistic
            ScanSettings settings = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
            scanner.startScan(null, settings, mScanCallback);
        }
    }

    private void stopScan() {
        BluetoothLeScanner scanner = bluetoothAdapter.getBluetoothLeScanner();
        if (scanner != null) scanner.stopScan(mScanCallback);
    }

    private void connect(Result result, Map<String, Object> args) {
        if (args.containsKey("address")) {
            String address = (String) args.get("address");
            disconnect();

            new DeviceConnFactoryManager.Build()
                    .setId(id)
                    // Set the connection method
                    .setConnMethod(DeviceConnFactoryManager.CONN_METHOD.BLUETOOTH)
                    // Set the connected Bluetooth mac address
                    .setMacAddress(address)
                    .build();
            // Open port
            threadPool = ThreadPool.getInstantiation();
            threadPool.addSerialTask(() -> DeviceConnFactoryManager.getDeviceConnFactoryManagers()[id].openPort());

            result.success(true);
        } else {
            result.error("invalid_argument", "Argument 'address' not found", null);
        }
    }

    private void connectUSB(Result result) {
        disconnect();

        UsbManager usbManager = (UsbManager) activity.getSystemService(Context.USB_SERVICE);

        HashMap<String, UsbDevice> deviceList = usbManager.getDeviceList();

        Set<String> deviceSet = deviceList.keySet();
        String[] devInfo = new String[deviceSet.size()];
        deviceSet.toArray(devInfo);

        PendingIntent mPermissionIntent = PendingIntent.getBroadcast(context, 0, new Intent("com.android.example.USB_PERMISSION"), 0);

        UsbDevice usbDevPicked = null;

        for (int i = 0; i < devInfo.length; ++i) {
            UsbDevice usbDevice = (UsbDevice) deviceList.get(devInfo[i]);

            assert usbDevice != null;

            UsbInterface usbInterface = usbDevice.getInterface(0);

            if (!usbManager.hasPermission(usbDevice)) {
                usbManager.requestPermission(usbDevice, mPermissionIntent);
            }

            if (usbInterface.getInterfaceClass() == 7 && usbDevice.getInterfaceCount() > 0) {
                usbDevPicked = usbDevice;
                break;
            }
        }

//        Iterator<UsbDevice> deviceIterator = deviceList.values().iterator();
//        while (deviceIterator.hasNext()) {
//            UsbDevice device = deviceIterator.next();
//
//            PendingIntent mPermissionIntent = PendingIntent.getBroadcast(context, 0, new Intent("com.android.example.USB_PERMISSION"), 0);
//            manager.requestPermission(device, mPermissionIntent);
//            String Model = device.getDeviceName();
//
//            int DeviceID = device.getDeviceId();
//            int Vendor = device.getVendorId();
//            int Product = device.getProductId();
//            int Class = device.getDeviceClass();
//            int Subclass = device.getDeviceSubclass();
//
//            Log.d(TAG, "Model: " + Model);
//            Log.d(TAG, "DeviceID: " + DeviceID);
//            Log.d(TAG, "Vendor: " + Vendor);
//            Log.d(TAG, "Product: " + Product);
//            Log.d(TAG, "Class: " + Class);
//            Log.d(TAG, "Subclass: " + Subclass);
//        }

        new DeviceConnFactoryManager.Build()
                .setId(id)
                // Set the connection method
                .setConnMethod(DeviceConnFactoryManager.CONN_METHOD.USB)
                // Set the connected USB device
                .setUsbDevice(usbDevPicked)
                // Set the context
                .setContext(context)
                .build();
        // Open port
        threadPool = ThreadPool.getInstantiation();
        threadPool.addSerialTask(() -> DeviceConnFactoryManager.getDeviceConnFactoryManagers()[id].openPort());

        result.success(true);
    }

    /**
     * Reconnect to recycle the last connected object to avoid memory leaks
     */
    private boolean disconnect() {
        DeviceConnFactoryManager manager = DeviceConnFactoryManager.getDeviceConnFactoryManagers()[id];
        if (manager != null && manager.mPort != null) {
            // reader is null while openPort() is still opening the port on the
            // serial thread pool; cancelling it blindly here crashed with a
            // NullPointerException when disconnect() raced with connect().
            if (manager.reader != null) {
                manager.reader.cancel();
            }
            manager.mPort.closePort();
            manager.mPort = null;
        }
        return true;
    }

    private boolean destroy() {
        DeviceConnFactoryManager.closeAllPort();
        if (threadPool != null) {
            threadPool.stopThreadPool();
        }

        return true;
    }

    @SuppressWarnings("unchecked")
    private void writeData(Result result, Map<String, Object> args) {
        if (args.containsKey("bytes")) {
            final ArrayList<Integer> bytes = Objects.requireNonNull((ArrayList<Integer>) args.get("bytes"));

            threadPool = ThreadPool.getInstantiation();
            threadPool.addSerialTask(() -> {
                try {
                    DeviceConnFactoryManager manager = DeviceConnFactoryManager.getDeviceConnFactoryManagers()[id];
                    if (manager == null || manager.mPort == null) {
                        replyOnMainThread(() -> result.error("not_connected", "Printer port is not open", null));
                        return;
                    }

                    Vector<Byte> vectorData = new Vector<>();
                    for (int i = 0; i < bytes.size(); ++i) {
                        Integer val = bytes.get(i);
                        vectorData.add(Byte.valueOf(Integer.toString(val > 127 ? val - 256 : val)));
                    }

                    // sendDataImmediately() reports whether the write actually
                    // reached the port, so a failed write can be surfaced to
                    // Dart instead of being reported as a silent success.
                    boolean success = manager.sendDataImmediately(vectorData);
                    if (success) {
                        replyOnMainThread(() -> result.success(true));
                    } else {
                        replyOnMainThread(() -> result.error("write_failed", "Failed to write data to printer", null));
                    }
                } catch (Exception e) {
                    replyOnMainThread(() -> result.error("write_failed", e.getMessage(), null));
                }
            });
        } else {
            result.error("bytes_empty", "Bytes param is empty", null);
        }
    }

    // MethodChannel.Result must be completed on the main thread; the write
    // task above runs on the serial worker thread.
    private void replyOnMainThread(Runnable reply) {
        if (activity != null) {
            activity.runOnUiThread(reply);
        } else {
            reply.run();
        }
    }

    @Override
    public boolean onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        if (requestCode == REQUEST_COARSE_LOCATION_PERMISSIONS) {
            final boolean granted = grantResults != null && grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            final List<Result> waiting = new ArrayList<>(pendingPermissionResults);
            pendingPermissionResults.clear();
            for (Result r : waiting) {
                if (granted) {
                    r.success(true);
                } else {
                    r.error("no_permissions", "This app requires location permissions for scanning", null);
                }
            }
            return true;
        }
        return false;
    }

    private void createChannel(BinaryMessenger binaryMessenger) {
        channel = new MethodChannel(binaryMessenger, NAMESPACE + "/methods");
        channel.setMethodCallHandler(this);

        stateChannel = new EventChannel(binaryMessenger, NAMESPACE + "/state");
        StreamHandler stateStreamHandler = new StreamHandler() {
            private EventSink sink;

            private final BroadcastReceiver mReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    final String action = intent.getAction();
                    Log.d(TAG, "stateStreamHandler, current action: " + action);

                    if (sink == null) {
                        return;
                    }

                    if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
                        threadPool = null;
                        sink.success(intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1));
                    } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                        if (isConnectedPrinter(intent)) {
                            sink.success(1);
                        }
                    } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                        if (isConnectedPrinter(intent)) {
                            threadPool = null;
                            sink.success(0);
                        }
                    }
                }

                // ACL broadcasts fire for every Bluetooth peripheral (headsets,
                // watches, ...). Only forward events for the printer we are
                // actually connected to, otherwise unrelated devices flip the
                // printer connection state.
                private boolean isConnectedPrinter(Intent intent) {
                    BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
                    DeviceConnFactoryManager manager = DeviceConnFactoryManager.getDeviceConnFactoryManagers()[id];
                    if (device == null || device.getAddress() == null || manager == null) {
                        return false;
                    }
                    return device.getAddress().equals(manager.getMacAddress());
                }
            };

            @Override
            public void onListen(Object o, EventSink eventSink) {
                sink = eventSink;
                IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
                filter.addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED);
                filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
                filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
                activity.registerReceiver(mReceiver, filter);
            }

            @Override
            public void onCancel(Object o) {
                sink = null;
                activity.unregisterReceiver(mReceiver);
            }
        };
        stateChannel.setStreamHandler(stateStreamHandler);
    }

    @Override
    public void onAttachedToEngine(@NonNull FlutterPluginBinding binding) {
        createChannel(binding.getBinaryMessenger());
    }

    @Override
    public void onDetachedFromEngine(@NonNull FlutterPluginBinding binding) {
        channel.setMethodCallHandler(null);
        stateChannel.setStreamHandler(null);
    }

    @Override
    public void onAttachedToActivity(@NonNull ActivityPluginBinding binding) {
        activity = binding.getActivity();
        BluetoothManager bluetoothManager = (BluetoothManager) activity.getSystemService(Context.BLUETOOTH_SERVICE);
        bluetoothAdapter = bluetoothManager.getAdapter();

        activityPluginBinding = binding;
        binding.addRequestPermissionsResultListener(this);
        binding.addActivityResultListener(this);
    }

    @Override
    public void onDetachedFromActivityForConfigChanges() {
        onDetachedFromActivity();
    }

    @Override
    public void onReattachedToActivityForConfigChanges(@NonNull ActivityPluginBinding binding) {
        onAttachedToActivity(binding);
    }

    @Override
    public void onDetachedFromActivity() {
        if (activityPluginBinding != null) {
            activityPluginBinding.removeRequestPermissionsResultListener(this);
            activityPluginBinding.removeActivityResultListener(this);
            activityPluginBinding = null;
        }
    }
}
