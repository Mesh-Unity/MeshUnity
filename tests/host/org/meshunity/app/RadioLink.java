// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

abstract class RadioLink {
    interface Listener {
        void ready();
        void received(byte[] frame);
        void closed(String reason);
    }
    interface Written { void result(boolean ok); }
    abstract void write(byte[] frame, Written callback);
    void readAvailable() { }
    void close() { }
    void failed(String reason) { throw new AssertionError(reason); }
}
