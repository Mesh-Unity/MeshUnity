// SPDX-License-Identifier: GPL-3.0-only
package android.content;

import java.util.Map;

/** Host stub: only what Gateway reads in the protocol tests. */
public interface SharedPreferences {
    Map<String, ?> getAll();
    String getString(String key, String fallback);
}
