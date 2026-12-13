// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

/** Host stub: the node fields Gateway uses (the real Store needs SQLite). */
final class Store {
    static final class Node {
        String id = "", name = "";
        long heard;

        String label() { return name.isEmpty() ? id : name; }
    }
}
