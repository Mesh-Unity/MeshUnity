// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.PendingIntent;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Handler;

import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.UUID;

abstract class RadioLink implements Closeable {
    interface Listener {
        void ready();
        void received(byte[] frame);
        void closed(String reason);
    }

    interface Written { void result(boolean success); }

    final Handler handler;
    final Listener listener;
    final Wire.Network network;
    final String label;
    volatile boolean closed;

    RadioLink(Handler handler, Listener listener, Wire.Network network, String label) {
        this.handler = handler;
        this.listener = listener;
        this.network = network;
        this.label = label;
    }

    abstract void start();
    abstract void write(byte[] frame, Written callback);
    void readAvailable() { }
    int maxFrameBytes() { return network.maxHost; }
    @Override public abstract void close();

    void failed(String reason) {
        if (closed) return;
        close();
        handler.post(() -> listener.closed(reason));
    }

    abstract static class Framed extends RadioLink {
        private final Wire.Stream parser;

        Framed(Handler handler, Listener listener, Wire.Network network, String label) {
            super(handler, listener, network, label);
            parser = new Wire.Stream(network, frame -> handler.post(() -> {
                if (!closed) listener.received(frame);
            }));
        }

        void read(byte[] bytes, int count) { parser.accept(bytes, count); }

        @Override void write(byte[] frame, Written callback) {
            try {
                callback.result(!closed && writeRaw(network.frame(frame)));
            } catch (IOException exception) {
                callback.result(false);
                failed(exception.getMessage());
            }
        }

        abstract boolean writeRaw(byte[] bytes) throws IOException;
    }

    static final class Tcp extends Framed {
        private final String host;
        private final int port;
        private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
        private volatile Socket socket;

        Tcp(Handler handler, Listener listener, Wire.Network network, String host, int port) {
            super(handler, listener, network, host + ":" + port);
            this.host = host;
            this.port = port;
        }

        @Override void start() {
            new Thread(() -> {
                try {
                    Socket connection = new Socket();
                    socket = connection;
                    if (closed) { connection.close(); return; }
                    connection.connect(new InetSocketAddress(host, port), 5000);
                    connection.setTcpNoDelay(true);
                    handler.post(() -> { if (!closed) listener.ready(); });
                    byte[] buffer = new byte[1024];
                    int n;
                    while (!closed && (n = connection.getInputStream().read(buffer)) >= 0) read(buffer, n);
                    failed("Conexão TCP encerrada");
                } catch (IOException e) {
                    failed("TCP: " + e.getMessage());
                }
            }, "tcp-" + network.name()).start();
        }

        @Override void write(byte[] frame, Written callback) {
            if (closed) { callback.result(false); return; }
            io.execute(() -> super.write(frame, success -> handler.post(() -> callback.result(success))));
        }

        @Override boolean writeRaw(byte[] bytes) throws IOException {
            if (socket == null || !socket.isConnected()) return false;
            socket.getOutputStream().write(bytes);
            return true;
        }

        @Override public void close() {
            closed = true;
            io.shutdownNow();
            if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        }
    }

    static final class Usb extends Framed {
        private final UsbManager manager;
        private final UsbDevice device;
        private final int baud;
        private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();
        private volatile UsbDeviceConnection connection;
        private UsbEndpoint input, output;

        Usb(Handler handler, Listener listener, Wire.Network network, UsbManager manager, UsbDevice device, int baud) {
            super(handler, listener, network, device.getProductName() == null ? device.getDeviceName() : device.getProductName());
            this.manager = manager;
            this.device = device;
            this.baud = baud;
        }

        static boolean supported(UsbDevice device) {
            for (int i = 0; i < device.getInterfaceCount(); i++) {
                int kind = device.getInterface(i).getInterfaceClass();
                if (kind == UsbConstants.USB_CLASS_CDC_DATA || (device.getVendorId() == 0x10c4 && device.getProductId() == 0xea60)) return true;
            }
            return false;
        }

        @Override void start() {
            new Thread(() -> {
                try {
                    UsbInterface control = null, data = null;
                    boolean cp210x = device.getVendorId() == 0x10c4 && device.getProductId() == 0xea60;
                    for (int i = 0; i < device.getInterfaceCount(); i++) {
                        UsbInterface candidate = device.getInterface(i);
                        if (candidate.getInterfaceClass() == UsbConstants.USB_CLASS_COMM) control = candidate;
                        if (candidate.getInterfaceClass() == UsbConstants.USB_CLASS_CDC_DATA || cp210x) data = candidate;
                    }
                    connection = manager.openDevice(device);
                    if (closed) { if (connection != null) connection.close(); return; }
                    if (data == null || connection == null || !connection.claimInterface(data, true)) throw new IOException("USB serial indisponível");
                    for (int i = 0; i < data.getEndpointCount(); i++) {
                        UsbEndpoint ep = data.getEndpoint(i);
                        if (ep.getType() != UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
                        if (ep.getDirection() == UsbConstants.USB_DIR_IN) input = ep;
                        else output = ep;
                    }
                    if (input == null || output == null) throw new IOException("USB sem endpoints seriais");
                    if (cp210x) {
                        control(0x41, 0, 1, data.getId(), null);
                        control(0x41, 0x1e, 0, data.getId(), Wire.le(baud));
                        control(0x41, 3, 0x0800, data.getId(), null);
                        control(0x41, 7, 0x0303, data.getId(), null);
                    } else if (control != null) {
                        connection.claimInterface(control, true);
                        byte[] line = Wire.join(Wire.le(baud), new byte[]{0, 0, 8});
                        control(0x21, 0x20, 0, control.getId(), line);
                        control(0x21, 0x22, 3, control.getId(), null);
                    }
                    handler.post(() -> { if (!closed) listener.ready(); });
                    byte[] buffer = new byte[1024];
                    while (!closed) {
                        int count = connection.bulkTransfer(input, buffer, buffer.length, 300);
                        if (count > 0) read(buffer, count);
                        else if (!manager.getDeviceList().containsKey(device.getDeviceName())) throw new IOException("Rádio USB removido");
                    }
                } catch (IOException | RuntimeException e) {
                    failed("USB: " + e.getMessage());
                }
            }, "usb-" + network.name()).start();
        }

        private void control(int type, int request, int value, int index, byte[] data) throws IOException {
            int length = data == null ? 0 : data.length;
            if (connection.controlTransfer(type, request, value, index, data, length, 700) != length) throw new IOException("Falha na configuração serial");
        }

        @Override void write(byte[] frame, Written callback) {
            if (closed) { callback.result(false); return; }
            io.execute(() -> super.write(frame, success -> handler.post(() -> callback.result(success))));
        }

        @Override boolean writeRaw(byte[] bytes) {
            int pos = 0;
            while (pos < bytes.length && !closed) {
                int n = connection.bulkTransfer(output, bytes, pos, bytes.length - pos, 1200);
                if (n <= 0) return false;
                pos += n;
            }
            return pos == bytes.length;
        }

        @Override public void close() {
            closed = true;
            io.shutdownNow();
            if (connection != null) connection.close();
        }
    }

    /** Reason of a link closed because the radio refused the pairing (wrong or changed PIN). */
    static final String PAIRING_REFUSED = "Pareamento Bluetooth recusado";
    /** The link encryption failed with the keys of the saved pairing (MIC failure): the bond no longer matches the radio. */
    static final String PAIRING_STALE = "Pareamento salvo não confere";
    /** Lost after the link came up but before the radio answered (encryption or GATT setup): range, or a stale bond. */
    static final String HANDSHAKE_LOST = "A conexão caiu antes de concluir";
    /** The radio never answered the connection request: off, out of range or busy with another phone. */
    static final String NOT_REACHED = "O rádio não respondeu";

    /**
     * Readable cause of a Bluetooth link lost with this status (GATT or HCI code; Android gives only the number). The
     * code stays in parentheses for diagnosis. {@code linked}: the link came up; {@code ready}: the radio answered.
     */
    static String bleCause(int status, boolean linked, boolean ready) {
        if (authFailure(status)) return PAIRING_REFUSED + " (" + status + "): PIN incorreto ou trocado no rádio";
        switch (status) {
            case 61:
                return PAIRING_STALE + " (61): a criptografia falhou com a chave guardada no celular. O rádio pode ter "
                        + "sido restaurado, trocado de PIN ou apagado os pareamentos";
            case 8:
                if (ready) return "O rádio parou de responder (8): ficou fora de alcance, desligou ou reiniciou";
                if (linked) return HANDSHAKE_LOST + " (8): o rádio parou de responder durante a criptografia ou a sincronização. "
                        + "Pode ser sinal fraco ou um pareamento salvo que não vale mais";
                return NOT_REACHED + " (8): desligado ou fora de alcance";
            case 19:
                return "O rádio encerrou a conexão (19): ele reiniciou ou outro celular conectou nele";
            case 22:
                return "O Android encerrou a conexão (22): o app tenta de novo";
            case 34:
                return "O rádio deixou de responder ao controle da conexão (34): sinal fraco ou rádio travado";
            case 62:
            case 147:
                return NOT_REACHED + " (" + status + "): não foi possível abrir a conexão. Rádio desligado ou fora de alcance";
            case 133:
                return (linked ? HANDSHAKE_LOST : NOT_REACHED) + " (133): falha genérica do Bluetooth do Android. Rádio fora de "
                        + "alcance, ocupado com outro celular, ou Bluetooth do celular instável";
            case 257:
                return "O Bluetooth do celular falhou (257): desligue e ligue o Bluetooth";
            case 0:
                return ready ? "O rádio desconectou (0)" : linked ? HANDSHAKE_LOST + " (0): o rádio desconectou durante a sincronização"
                        : NOT_REACHED + " (0): a conexão foi recusada";
            default:
                return (ready ? "Conexão Bluetooth perdida" : linked ? HANDSHAKE_LOST : NOT_REACHED) + " (" + status + ")";
        }
    }

    /**
     * GATT statuses of a refused pairing: insufficient authentication (5) or encryption (15), and the stack's
     * GATT_AUTH_FAIL (137), which Android reports when the PIN typed does not match.
     */
    static boolean authFailure(int status) { return status == 5 || status == 15 || status == 137; }

    static final class Ble extends RadioLink {
        private static final UUID CCC = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

        private final Context context;
        private final BluetoothDevice device;
        private final BleProfile profile;
        private final ArrayDeque<Pending> writes = new ArrayDeque<>();
        private BluetoothGatt gatt;
        private BluetoothGattCharacteristic tx, rx;
        private int mtu = 23;
        private int readFailures;
        private boolean initialized, reading, shouldRead, ready, discovering;
        private Pending writing;
        private boolean linked;
        private final Runnable timeout = () -> failed(ready ? "O rádio parou de responder: a última troca de dados ficou sem resposta"
                : linked ? HANDSHAKE_LOST + ": o rádio conectou mas não concluiu a sincronização Bluetooth em 18 s"
                : NOT_REACHED + " em 18 s: desligado, fora de alcance ou conectado a outro celular");
        private final Runnable retryRead = this::readAvailable;

        Ble(Handler handler, Listener listener, Wire.Network network, Context context, BluetoothDevice device) {
            super(handler, listener, network, device.getAddress());
            this.context = context;
            this.device = device;
            profile = BleProfile.forNetwork(network);
        }

        @Override void start() {
            try {
                gatt = device.connectGatt(context, false, callbacks, BluetoothDevice.TRANSPORT_LE);
                if (gatt == null) failed("Bluetooth indisponível");
                else handler.postDelayed(timeout, 18000);
            } catch (SecurityException e) { failed("Permissão Bluetooth necessária"); }
        }

        @Override void write(byte[] frame, Written callback) {
            if (closed || !ready || frame.length > mtu - 3 || writes.size() >= 64) {
                callback.result(false);
                return;
            }
            writes.add(new Pending(frame, callback));
            pump();
        }

        @Override int maxFrameBytes() { return mtu - 3; }

        /** Connection interval asked of Android: PowerPolicy.LINK_LOW_POWER, LINK_BALANCED or LINK_HIGH. */
        void priority(int level) {
            if (closed || gatt == null) return;
            int value = level == PowerPolicy.LINK_HIGH ? BluetoothGatt.CONNECTION_PRIORITY_HIGH
                    : level == PowerPolicy.LINK_LOW_POWER ? BluetoothGatt.CONNECTION_PRIORITY_LOW_POWER : BluetoothGatt.CONNECTION_PRIORITY_BALANCED;
            try { gatt.requestConnectionPriority(value); } catch (RuntimeException ignored) { } // no permission, or stack gone
        }

        @Override void readAvailable() {
            if (closed || profile.read == null || !ready) return;
            handler.removeCallbacks(retryRead);
            shouldRead = true;
            pump();
        }

        private void discover() {
            if (closed || discovering) return;
            discovering = true;
            if (!gatt.discoverServices()) failed("Falha ao descobrir serviços BLE");
        }

        private void pump() {
            try {
                pumpNext();
            } catch (RuntimeException gone) {
                // The Bluetooth stack went away (Bluetooth turned off): Android throws DeadSystemException or
                // DeadObjectException wrapped in a RuntimeException. The link is lost, not the app.
                reading = false;
                failed("Bluetooth desligado ou indisponível"); // close() fails the pending writes
            }
        }

        private void pumpNext() {
            if (closed || writing != null || reading || !ready) return;
            if (shouldRead) {
                shouldRead = false;
                reading = gatt.readCharacteristic(rx);
                if (reading) { handler.postDelayed(timeout, 7000); return; }
                retryRead("Android recusou a leitura BLE");
                if (closed) return;
            }
            writing = writes.poll();
            if (writing == null) return;
            int type = (tx.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                    ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
            boolean accepted;
            if (Build.VERSION.SDK_INT >= 33) {
                accepted = gatt.writeCharacteristic(tx, writing.bytes, type) == BluetoothStatusCodes.SUCCESS;
            } else {
                tx.setWriteType(type);
                tx.setValue(writing.bytes);
                accepted = gatt.writeCharacteristic(tx);
            }
            if (accepted) handler.postDelayed(timeout, 7000);
            else finishWrite(false);
        }

        private void finishWrite(boolean success) {
            handler.removeCallbacks(timeout);
            Pending current = writing;
            writing = null;
            if (current != null) current.callback.result(success);
            pump();
        }

        private void notifyFrame(BluetoothGattCharacteristic characteristic, byte[] bytes) {
            handler.post(() -> {
                if (closed || !profile.notification.equals(characteristic.getUuid())) return;
                if (profile.read != null) {
                    readAvailable();
                } else if (bytes != null && bytes.length > 0) listener.received(bytes);
            });
        }

        private void readFrame(byte[] bytes, int status) {
            handler.post(() -> {
                if (closed || !reading) return;
                handler.removeCallbacks(timeout);
                reading = false;
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    readFailures = 0;
                    if (bytes != null && bytes.length > 0) {
                        shouldRead = true;
                        listener.received(bytes);
                    }
                } else if (authFailure(status)) {
                    failed(bleCause(status, true, false));
                    return;
                } else {
                    shouldRead = false;
                    retryRead("Rádio recusou a leitura BLE (" + status + ")");
                }
                pump();
            });
        }

        private void retryRead(String error) {
            if (++readFailures == 4) {
                failed(error);
                return;
            }
            handler.removeCallbacks(retryRead);
            handler.postDelayed(retryRead, 180L * readFailures);
        }

        private final BluetoothGattCallback callbacks = new BluetoothGattCallback() {
            @Override public void onConnectionStateChange(BluetoothGatt connection, int status, int state) {
                handler.post(() -> {
                    if (closed) return;
                    if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                        failed(bleCause(status, linked, ready));
                    } else if (state == BluetoothProfile.STATE_CONNECTED) {
                        linked = true;
                        if (!connection.requestMtu(512)) discover();
                        else handler.postDelayed(Ble.this::discover, 3000);
                    }
                });
            }

            @Override public void onMtuChanged(BluetoothGatt connection, int value, int status) {
                handler.post(() -> {
                    if (closed) return;
                    if (status == BluetoothGatt.GATT_SUCCESS) mtu = value;
                    discover();
                });
            }

            @Override public void onServicesDiscovered(BluetoothGatt connection, int status) {
                handler.post(() -> {
                    if (closed) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        failed("Falha ao descobrir serviços BLE (" + status + ")");
                        return;
                    }
                    BluetoothGattService service = connection.getService(profile.service);
                    if (service == null) {
                        failed("Serviço " + network.title + " ausente no rádio");
                        return;
                    }
                    int writeProperties = BluetoothGattCharacteristic.PROPERTY_WRITE;
                    if (profile.read == null) writeProperties |= BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE;
                    tx = service.getCharacteristic(profile.write);
                    if (tx == null || (tx.getProperties() & writeProperties) == 0) {
                        failed("Canal de escrita BLE indisponível");
                        return;
                    }
                    if (profile.read != null) {
                        rx = service.getCharacteristic(profile.read);
                        if (rx == null || (rx.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) == 0) {
                            failed("Canal de leitura BLE indisponível");
                            return;
                        }
                    }
                    BluetoothGattCharacteristic notify = service.getCharacteristic(profile.notification);
                    BluetoothGattDescriptor descriptor = notify == null ? null : notify.getDescriptor(CCC);
                    if (descriptor == null) {
                        failed("Canal de notificações BLE indisponível");
                        return;
                    }
                    if (!connection.setCharacteristicNotification(notify, true)) {
                        failed("Falha ao registrar notificações BLE no Android");
                        return;
                    }
                    boolean accepted;
                    if (Build.VERSION.SDK_INT >= 33) {
                        accepted = connection.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS;
                    } else {
                        descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                        accepted = connection.writeDescriptor(descriptor);
                    }
                    if (!accepted) failed("Falha ao habilitar notificações BLE");
                });
            }

            @Override public void onDescriptorWrite(BluetoothGatt connection, BluetoothGattDescriptor descriptor, int status) {
                handler.post(() -> {
                    if (closed || initialized) return;
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        failed(authFailure(status) ? bleCause(status, true, false) : "O rádio recusou as notificações Bluetooth (" + status + ")");
                        return;
                    }
                    initialized = true;
                    ready = true;
                    handler.removeCallbacks(timeout);
                    listener.ready();
                });
            }

            @Override public void onCharacteristicChanged(BluetoothGatt connection, BluetoothGattCharacteristic c, byte[] value) {
                notifyFrame(c, value.clone());
            }

            @Deprecated @Override public void onCharacteristicChanged(BluetoothGatt connection, BluetoothGattCharacteristic c) {
                byte[] value = c.getValue();
                notifyFrame(c, value == null ? null : value.clone());
            }

            @Override public void onCharacteristicRead(BluetoothGatt connection, BluetoothGattCharacteristic c, byte[] value, int status) {
                readFrame(value.clone(), status);
            }

            @Deprecated @Override public void onCharacteristicRead(BluetoothGatt connection, BluetoothGattCharacteristic c, int status) {
                byte[] bytes = c.getValue();
                readFrame(bytes == null ? null : bytes.clone(), status);
            }

            @Override public void onCharacteristicWrite(BluetoothGatt connection, BluetoothGattCharacteristic c, int status) {
                handler.post(() -> { if (!closed) finishWrite(status == BluetoothGatt.GATT_SUCCESS); });
            }
        };

        @Override public void close() {
            closed = true;
            handler.removeCallbacks(timeout);
            handler.removeCallbacks(retryRead);
            if (gatt != null) {
                try { gatt.disconnect(); } catch (RuntimeException stackGone) { }
                try { gatt.close(); } catch (RuntimeException stackGone) { }
            }
            if (writing != null) { writing.callback.result(false); writing = null; }
            Pending pending;
            while ((pending = writes.poll()) != null) pending.callback.result(false);
        }

        private static final class Pending {
            final byte[] bytes;
            final Written callback;
            Pending(byte[] bytes, Written callback) { this.bytes = bytes; this.callback = callback; }
        }
    }
}
