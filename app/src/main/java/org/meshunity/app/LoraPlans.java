// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * LoRa plans of both firmwares, copied from their sources so the app offers exactly what each one implements.
 * Meshtastic: the RegionCode and ModemPreset enums (protobufs config.proto), the regions[] table of
 * RadioInterface.cpp (band, power limit, duty cycle, profile) and modemPresetToParams() of MeshRadio.h.
 * MeshCore: the radio presets the community suggests (api.meshcore.nz/api/v1/config), which the official app lists.
 */
final class LoraPlans {
    private LoraPlans() { }

    static final java.text.NumberFormat MHZ = java.text.NumberFormat.getNumberInstance(new Locale("pt", "BR"));
    static {
        MHZ.setMinimumFractionDigits(0);
        MHZ.setMaximumFractionDigits(4);
    }

    static String mhz(double value) { return MHZ.format(value); }

    // ---- Meshtastic presets (ModemPreset) ----

    /** Firmware profile of a region: which presets it allows and the spacing/padding of its frequency slots. */
    static final int STD = 0, EU868 = 1, UNDEF = 2, LITE = 3, NARROW = 4, HAM_20KHZ = 5, HAM_100KHZ = 6;

    static final class Preset {
        final int value; final String name, title; final double bw, wideBw; final int sf, cr; final boolean deprecated;
        Preset(int value, String name, String title, double bw, double wideBw, int sf, int cr, boolean deprecated) {
            this.value = value; this.name = name; this.title = title; this.bw = bw; this.wideBw = wideBw;
            this.sf = sf; this.cr = cr; this.deprecated = deprecated;
        }
        double bandwidth(boolean wideLora) { return wideLora ? wideBw : bw; }
        String detail(boolean wideLora) { return mhz(bandwidth(wideLora)) + " kHz · SF" + sf + " · CR 4/" + cr; }
    }

    /** ModemPreset in enum order; name is what the firmware hashes when the primary channel has no name. */
    static final Preset[] PRESETS = {
            new Preset(0, "LongFast", "Long Fast", 250, 812.5, 11, 5, false),
            new Preset(1, "LongSlow", "Long Slow", 125, 406.25, 12, 8, true),
            // No case in modemPresetToParams(): the firmware falls back to Long Fast's parameters.
            new Preset(2, "VLongSlow", "Very Long Slow", 250, 812.5, 11, 5, true),
            new Preset(3, "MediumSlow", "Medium Slow", 250, 812.5, 10, 5, false),
            new Preset(4, "MediumFast", "Medium Fast", 250, 812.5, 9, 5, false),
            new Preset(5, "ShortSlow", "Short Slow", 250, 812.5, 8, 5, false),
            new Preset(6, "ShortFast", "Short Fast", 250, 812.5, 7, 5, false),
            new Preset(7, "LongMod", "Long Moderate", 125, 406.25, 11, 8, false),
            new Preset(8, "ShortTurbo", "Short Turbo", 500, 1625, 7, 5, false),
            new Preset(9, "LongTurbo", "Long Turbo", 500, 1625, 11, 8, false),
            new Preset(10, "LiteFast", "Lite Fast", 125, 125, 9, 5, false),
            new Preset(11, "LiteSlow", "Lite Slow", 125, 125, 10, 5, false),
            new Preset(12, "NarrowFast", "Narrow Fast", 62.5, 62.5, 7, 6, false),
            new Preset(13, "NarrowSlow", "Narrow Slow", 62.5, 62.5, 8, 6, false),
            new Preset(14, "TinyFast", "Tiny Fast", 15.6, 15.6, 7, 5, false),
            new Preset(15, "TinySlow", "Tiny Slow", 15.6, 15.6, 8, 6, false),
            new Preset(16, "MediumTurbo", "Medium Turbo", 500, 1625, 9, 5, false),
    };

    static Preset preset(int value) { return value >= 0 && value < PRESETS.length ? PRESETS[value] : PRESETS[0]; }

    /** Presets each profile accepts (PRESETS_* arrays of RadioInterface.cpp). */
    static int[] presetsOf(int profile) {
        switch (profile) {
            case EU868: return new int[]{0, 1, 3, 4, 5, 6, 7};
            case UNDEF: return new int[]{0};
            case LITE: return new int[]{10, 11};
            case NARROW: return new int[]{12, 13};
            case HAM_20KHZ: return new int[]{14, 15};
            case HAM_100KHZ: return new int[]{12, 13};
            default: return new int[]{0, 1, 3, 4, 5, 6, 7, 8, 9, 16};
        }
    }

    // ---- Meshtastic regions (RegionCode) ----

    static final class Region {
        final int value; final String code, title; final double start, end; final int power; final double duty;
        final int profile, defaultPreset, overrideSlot; final boolean wideLora, licensed;
        Region(int value, String code, String title, double start, double end, double duty, int power, boolean wideLora,
               int profile, int defaultPreset, int overrideSlot) {
            this.value = value; this.code = code; this.title = title; this.start = start; this.end = end; this.duty = duty;
            this.power = power; this.wideLora = wideLora; this.profile = profile; this.defaultPreset = defaultPreset;
            this.overrideSlot = overrideSlot; this.licensed = profile == HAM_20KHZ || profile == HAM_100KHZ;
        }
        double spacing() { return profile == LITE ? 0.4 : 0; }
        double padding() {
            switch (profile) {
                case LITE: return 0.0375;
                case NARROW: return 0.0104;
                case HAM_20KHZ: return 0.0022;
                case HAM_100KHZ: return 0.01875;
                default: return 0;
            }
        }
        boolean audio() { return profile == STD || profile == UNDEF || profile == NARROW; }
        String band() { return mhz(start) + "–" + mhz(end) + " MHz"; }
        String limits() {
            return "Até " + power + " dBm · ciclo de trabalho " + (duty >= 100 ? "livre" : mhz(duty) + "%")
                    + (licensed ? " · exige licença de radioamador" : "");
        }
    }

    /** Every RegionCode. Those the firmware has no table entry for (UA_868, EU_874, EU_917) carry no band. */
    static final Region[] REGIONS = new Region[38];
    private static void region(int value, String code, String title, double start, double end, double duty, int power, boolean wide,
                               int profile, int preset, int slot) {
        REGIONS[value] = new Region(value, code, title, start, end, duty, power, wide, profile, preset, slot);
    }
    static {
        region(0, "UNSET", "Não definida", 902, 928, 100, 30, false, UNDEF, 0, 0);
        region(1, "US", "Estados Unidos (US 915)", 902, 928, 100, 30, false, STD, 0, 0);
        region(2, "EU_433", "Europa 433", 433, 434, 10, 10, false, STD, 0, 0);
        region(3, "EU_868", "Europa 868", 869.4, 869.65, 10, 27, false, EU868, 0, 0);
        region(4, "CN", "China", 470, 510, 100, 19, false, STD, 0, 0);
        region(5, "JP", "Japão", 920.5, 923.5, 100, 13, false, STD, 0, 0);
        region(6, "ANZ", "Austrália, Brasil e Nova Zelândia (ANZ 915)", 915, 928, 100, 30, false, STD, 0, 0);
        region(7, "KR", "Coreia do Sul", 920, 923, 100, 23, false, STD, 0, 0);
        region(8, "TW", "Taiwan", 920, 925, 100, 27, false, STD, 0, 0);
        region(9, "RU", "Rússia", 868.7, 869.2, 100, 20, false, STD, 0, 0);
        region(10, "IN", "Índia", 865, 867, 100, 30, false, STD, 0, 0);
        region(11, "NZ_865", "Nova Zelândia 865", 864, 868, 100, 36, false, STD, 0, 0);
        region(12, "TH", "Tailândia", 920, 925, 10, 27, false, STD, 0, 0);
        region(13, "LORA_24", "2,4 GHz (mundial)", 2400, 2483.5, 100, 10, true, STD, 0, 0);
        region(14, "UA_433", "Ucrânia 433", 433, 434.7, 10, 10, false, STD, 0, 0);
        region(15, "UA_868", "Ucrânia 868 (obsoleta)", 868, 868.6, 1, 14, false, STD, 0, 0);
        region(16, "MY_433", "Malásia 433", 433, 435, 100, 20, false, STD, 0, 0);
        region(17, "MY_919", "Malásia 919", 919, 924, 100, 27, false, STD, 0, 0);
        region(18, "SG_923", "Singapura 923", 917, 925, 100, 20, false, STD, 0, 0);
        region(19, "PH_433", "Filipinas 433", 433, 434.7, 100, 10, false, STD, 0, 0);
        region(20, "PH_868", "Filipinas 868", 868, 869.4, 100, 14, false, STD, 0, 0);
        region(21, "PH_915", "Filipinas 915", 915, 918, 100, 24, false, STD, 0, 0);
        region(22, "ANZ_433", "Austrália e Nova Zelândia 433", 433.05, 434.79, 100, 14, false, STD, 0, 0);
        region(23, "KZ_433", "Cazaquistão 433", 433.075, 434.775, 100, 10, false, STD, 0, 0);
        region(24, "KZ_863", "Cazaquistão 863", 863, 868, 100, 30, false, STD, 0, 0);
        region(25, "NP_865", "Nepal 865", 865, 868, 100, 30, false, STD, 0, 0);
        region(26, "BR_902", "Brasil 902", 902, 907.5, 100, 30, false, STD, 0, 0);
        region(27, "ITU1_2M", "Radioamador 2 m · ITU região 1", 144, 146, 100, 30, false, HAM_20KHZ, 14, 26);
        region(28, "ITU2_2M", "Radioamador 2 m · ITU região 2 (Américas)", 144, 148, 100, 30, false, HAM_20KHZ, 14, 51);
        region(29, "EU_866", "Europa 866 (Lite)", 865.6, 867.6, 2.5, 27, false, LITE, 10, 0);
        region(30, "EU_874", "Europa 874", 0, 0, 0, 0, false, STD, 0, 0);
        region(31, "EU_917", "Europa 917", 0, 0, 0, 0, false, STD, 0, 0);
        region(32, "EU_N_868", "Europa 868 estreita", 869.4, 869.65, 10, 27, false, NARROW, 13, 1);
        region(33, "ITU3_2M", "Radioamador 2 m · ITU região 3", 144, 148, 100, 30, false, HAM_20KHZ, 14, 33);
        region(34, "ITU1_70CM", "Radioamador 70 cm · ITU região 1", 430, 440, 100, 30, false, HAM_100KHZ, 13, 37);
        region(35, "ITU2_70CM", "Radioamador 70 cm · ITU região 2 (Américas)", 420, 450, 100, 30, false, HAM_100KHZ, 13, 137);
        region(36, "ITU3_70CM", "Radioamador 70 cm · ITU região 3", 430, 450, 100, 30, false, HAM_100KHZ, 13, 37);
        region(37, "ITU2_125CM", "Radioamador 1,25 m · ITU região 2 (Américas)", 220, 225, 100, 30, false, HAM_100KHZ, 13, 37);
    }

    static Region region(int value) { return value >= 0 && value < REGIONS.length && REGIONS[value] != null ? REGIONS[value] : REGIONS[0]; }

    /** True when the firmware has a band for this region (UA_868 was removed in 2.8; EU_874 and EU_917 have none yet). */
    static boolean hasBand(int value) { return value >= 0 && value < REGIONS.length && REGIONS[value] != null && REGIONS[value].end > 0; }

    /** Region list shown in the app: Brazil first, then the rest by name; "Não definida" stays on top. */
    static int[] regionOrder() {
        java.util.List<Integer> rest = new java.util.ArrayList<>();
        for (int i = 1; i < REGIONS.length; i++) if (i != 26 && i != 6) rest.add(i);
        java.text.Collator collator = java.text.Collator.getInstance(new Locale("pt", "BR"));
        rest.sort((a, b) -> collator.compare(REGIONS[a].title, REGIONS[b].title));
        int[] order = new int[rest.size() + 3];
        order[0] = 0; order[1] = 26; order[2] = 6;
        for (int i = 0; i < rest.size(); i++) order[i + 3] = rest.get(i);
        return order;
    }

    /** Manual bandwidth as stored (kHz, with 31, 62, 200, 400, 800 and 1600 standing for the fractional ones). */
    static double manualBandwidth(int stored) {
        switch (stored) {
            case 31: return 31.25;
            case 62: return 62.5;
            case 200: return 203.125;
            case 400: return 406.25;
            case 800: return 812.5;
            case 1600: return 1625;
            default: return stored;
        }
    }

    /** Number of frequency slots of a region for a bandwidth in kHz (frequencySlotCount of the firmware). */
    static int slots(Region region, double bwKhz) {
        if (region.value == 0 || region.end <= 0 || bwKhz <= 0) return 0;
        double width = region.spacing() + region.padding() * 2 + bwKhz / 1000;
        return (int) Math.round((region.end - region.start + region.spacing()) / width);
    }

    /** Centre frequency in MHz of a 0-based slot (applyModemConfig of the firmware), without the offset. */
    static double slotFrequency(Region region, double bwKhz, int slot) {
        double width = region.spacing() + region.padding() * 2 + bwKhz / 1000;
        return region.start + bwKhz / 2000 + region.padding() + slot * width;
    }

    /** djb2 over the UTF-8 bytes, as hash() in RadioInterface.cpp. */
    static long djb2(String text) {
        long hash = 5381;
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) hash = ((hash << 5) + hash + (b & 0xff)) & 0xffffffffL;
        return hash;
    }

    /**
     * 1-based slot the firmware uses (resolveFrequencySlot): channel_num when in range, then the region's fixed
     * slot, then the hash of the primary channel name (the preset name when the name is empty).
     */
    static int slot(Region region, double bwKhz, int channelNum, String channelName, String presetName) {
        int count = slots(region, bwKhz);
        if (channelNum > 0 && channelNum <= count) return channelNum;
        if (region.overrideSlot > 0 && region.overrideSlot <= count) return region.overrideSlot;
        if (count == 0) return 1;
        String name = channelName == null || channelName.isEmpty() ? presetName : channelName;
        return (int) (djb2(name == null ? "" : name) % count) + 1;
    }

    // ---- MeshCore community presets ----

    static final class McPreset {
        final String title; final double frequency, bandwidth; final int sf, cr;
        McPreset(String title, double frequency, int sf, double bandwidth, int cr) {
            this.title = title; this.frequency = frequency; this.sf = sf; this.bandwidth = bandwidth; this.cr = cr;
        }
        String label() {
            return title + " · " + mhz(frequency) + " MHz · " + mhz(bandwidth) + " kHz · SF" + sf + " · CR 4/" + cr;
        }
        boolean matches(double mhz, double bwKhz, int spreading, int coding) {
            return Math.abs(mhz - frequency) < 0.0006 && Math.abs(bwKhz - bandwidth) < 0.2 && spreading == sf && coding == cr;
        }
    }

    /** api.meshcore.nz suggested_radio_settings, Brazil first and the rest by name. */
    static final McPreset[] MC_PRESETS = {
            new McPreset("Brasil", 923.125, 8, 62.5, 8),
            new McPreset("Austrália", 915.800, 10, 250, 5),
            new McPreset("Austrália (estreito)", 916.575, 7, 62.5, 7),
            new McPreset("Austrália (médio)", 915.075, 9, 125, 5),
            new McPreset("Austrália: QLD", 923.125, 8, 62.5, 5),
            new McPreset("Austrália: SA, WA", 923.125, 8, 62.5, 8),
            new McPreset("Canadá", 910.525, 7, 62.5, 5),
            new McPreset("Costa Rica", 910.525, 11, 125, 5),
            new McPreset("Eslováquia", 869.618, 7, 62.5, 5),
            new McPreset("EUA", 910.525, 7, 62.5, 5),
            new McPreset("EUA: sul da Califórnia", 927.875, 7, 62.5, 5),
            new McPreset("Europa 433 MHz (longo alcance)", 433.650, 11, 250, 5),
            new McPreset("Europa 433 MHz (estreito)", 433.650, 8, 62.5, 8),
            new McPreset("Europa/Reino Unido (estreito)", 869.618, 8, 62.5, 8),
            new McPreset("Europa/Reino Unido (obsoleto)", 869.525, 11, 250, 5),
            new McPreset("Holanda", 869.618, 7, 62.5, 5),
            new McPreset("Holanda (Limburgo)", 869.618, 8, 62.5, 8),
            new McPreset("Hungria", 869.618, 7, 62.5, 5),
            new McPreset("Nova Zelândia (estreito)", 917.375, 7, 62.5, 5),
            new McPreset("Nova Zelândia (Gisborne)", 917.375, 11, 250, 5),
            new McPreset("Portugal 433", 433.375, 9, 62.5, 6),
            new McPreset("Portugal 868", 869.618, 7, 62.5, 6),
            new McPreset("República Tcheca (estreito)", 869.432, 7, 62.5, 5),
            new McPreset("Suíça", 869.618, 8, 62.5, 8),
            new McPreset("Tailândia", 921.000, 7, 62.5, 5),
            new McPreset("Vietnã (estreito)", 920.250, 8, 62.5, 5),
            new McPreset("Vietnã (obsoleto)", 920.250, 11, 250, 5),
    };

    /** Position in MC_PRESETS of the first preset with these parameters, or -1. */
    static int mcPreset(double mhz, double bwKhz, int spreading, int coding) {
        for (int i = 0; i < MC_PRESETS.length; i++) if (MC_PRESETS[i].matches(mhz, bwKhz, spreading, coding)) return i;
        return -1;
    }
}
