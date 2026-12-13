// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.util.JsonReader;
import android.util.JsonWriter;

import org.maplibre.android.MapLibre;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.offline.OfflineManager;
import org.maplibre.android.offline.OfflineRegion;
import org.maplibre.android.offline.OfflineRegionDefinition;
import org.maplibre.android.offline.OfflineRegionError;
import org.maplibre.android.offline.OfflineRegionStatus;
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition;
import org.maplibre.android.storage.FileSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;

/**
 * Map areas kept for offline use: MapLibre offline regions of the current OpenFreeMap style. Each region keeps
 * its name and creation date in its metadata. Export writes a MapLibre database holding only that region;
 * import merges such a file into the app's database.
 */
final class MapAreas {
    /** Largest area accepted, in tiles: OpenFreeMap asks clients to avoid bulk downloads. */
    static final long MAX_TILES = 6000;
    /** Vector tiles of OpenFreeMap stop at zoom 14; MapLibre draws the closer zooms from them. */
    static final int MAX_ZOOM = 14;

    static final class Area {
        final OfflineRegion region;
        final String name, style;
        final long created;
        final int minZoom, maxZoom;
        final LatLngBounds bounds;

        Area(OfflineRegion region) {
            this.region = region;
            String n = Text.get(R.string.map_area_default_name, region.getId()), s = "";
            long c = 0;
            int lo = 0, hi = 0;
            try (JsonReader json = new JsonReader(new InputStreamReader(new ByteArrayInputStream(region.getMetadata()), StandardCharsets.UTF_8))) {
                json.beginObject();
                while (json.hasNext()) {
                    switch (json.nextName()) {
                        case "name": n = json.nextString(); break;
                        case "created": c = json.nextLong(); break;
                        case "style": s = json.nextString(); break;
                        default: json.skipValue();
                    }
                }
                json.endObject();
            } catch (IOException | RuntimeException noMetadata) { /* keeps the defaults */ }
            OfflineRegionDefinition definition = region.getDefinition();
            LatLngBounds b = null;
            if (definition instanceof OfflineTilePyramidRegionDefinition) {
                OfflineTilePyramidRegionDefinition pyramid = (OfflineTilePyramidRegionDefinition) definition;
                b = pyramid.getBounds();
                lo = (int) pyramid.getMinZoom();
                hi = (int) Math.min(99, pyramid.getMaxZoom());
                if (s.isEmpty()) s = pyramid.getStyleURL();
            }
            name = n; created = c; style = s; minZoom = lo; maxZoom = hi; bounds = b;
        }
    }

    private MapAreas() { }

    static OfflineManager manager(Context context) {
        MapLibre.getInstance(context.getApplicationContext());
        return OfflineManager.getInstance(context.getApplicationContext());
    }

    /** Tiles of one tile set covering the bounds between two zooms (the estimate shown before downloading). */
    static long tiles(LatLngBounds bounds, int minZoom, int maxZoom) {
        long total = 0;
        for (int z = minZoom; z <= maxZoom; z++) {
            int n = 1 << z;
            int x1 = tileX(bounds.getLonWest(), n), x2 = tileX(bounds.getLonEast(), n);
            int y1 = tileY(bounds.getLatNorth(), n), y2 = tileY(bounds.getLatSouth(), n);
            long width = x2 >= x1 ? x2 - x1 + 1 : n - x1 + x2 + 1;
            total += width * (Math.abs(y2 - y1) + 1);
        }
        return total;
    }

    private static int tileX(double lon, int n) { return Math.max(0, Math.min(n - 1, (int) Math.floor((lon + 180) / 360 * n))); }

    private static int tileY(double lat, int n) {
        double rad = Math.toRadians(Math.max(-85.0511, Math.min(85.0511, lat)));
        return Math.max(0, Math.min(n - 1, (int) Math.floor((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * n)));
    }

    /** Rough size: about 25 KB per vector tile on average, plus the style, fonts and icons. */
    static long estimateBytes(long tiles) { return tiles * 25_000L + 2_000_000L; }

    static byte[] metadata(String name, String styleUrl, long created) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (JsonWriter json = new JsonWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8))) {
            json.beginObject().name("name").value(name).name("created").value(created).name("style").value(styleUrl).endObject();
        } catch (IOException impossible) { return new byte[0]; }
        return out.toByteArray();
    }

    interface Progress {
        void update(OfflineRegionStatus status);
        void failed(String message);
    }

    /** Creates the region and starts downloading it; progress arrives on the main thread. */
    static void download(Context context, String name, String styleUrl, LatLngBounds bounds, int minZoom, int maxZoom,
                         Consumer<OfflineRegion> created, Progress progress) {
        float ratio = Math.min(2f, context.getResources().getDisplayMetrics().density);
        OfflineTilePyramidRegionDefinition definition = new OfflineTilePyramidRegionDefinition(styleUrl, bounds, minZoom, maxZoom, ratio);
        manager(context).createOfflineRegion(definition, metadata(name, styleUrl, System.currentTimeMillis()),
                new OfflineManager.CreateOfflineRegionCallback() {
                    @Override public void onCreate(OfflineRegion region) {
                        created.accept(region);
                        watch(region, progress);
                        region.setDownloadState(OfflineRegion.STATE_ACTIVE);
                    }
                    @Override public void onError(String message) { progress.failed(message); }
                });
    }

    /** Resumes a region that stopped before completing. */
    static void resume(OfflineRegion region, Progress progress) {
        watch(region, progress);
        region.setDownloadState(OfflineRegion.STATE_ACTIVE);
    }

    private static void watch(OfflineRegion region, Progress progress) {
        region.setObserver(new OfflineRegion.OfflineRegionObserver() {
            @Override public void onStatusChanged(OfflineRegionStatus status) {
                progress.update(status);
                if (status.isComplete()) region.setDownloadState(OfflineRegion.STATE_INACTIVE);
            }
            @Override public void onError(OfflineRegionError error) {
                if (OfflineRegionError.REASON_CONNECTION.equals(error.getReason())) return; // retried by MapLibre
                progress.failed(error.getMessage());
            }
            @Override public void mapboxTileCountLimitExceeded(long limit) {
                region.setDownloadState(OfflineRegion.STATE_INACTIVE);
                progress.failed(Text.get(R.string.link_area_limit, limit));
            }
        });
    }

    // ---- Export and import ----

    private static File database(Context context) { return new File(FileSource.getResourcesCachePath(context), "mbgl-offline.db"); }

    /**
     * Writes a MapLibre database holding only one region into the given file. The app's database is copied and the
     * other regions, their tiles and the ambient cache are removed from the copy.
     */
    static void export(Context context, long regionId, File target) throws IOException {
        File source = database(context);
        if (!source.isFile()) throw new IOException(Text.get(R.string.link_area_none_saved));
        File work = new File(context.getCacheDir(), "area-export");
        deleteTree(work);
        if (!work.mkdirs()) throw new IOException(Text.get(R.string.link_area_export_failed));
        File copy = new File(work, "area.db");
        Files.copy(source.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
        for (String suffix : new String[]{"-wal", "-journal"}) {
            File extra = new File(source.getPath() + suffix);
            if (extra.isFile()) Files.copy(extra.toPath(), new File(copy.getPath() + suffix).toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(copy.getPath(), null, SQLiteDatabase.OPEN_READWRITE)) {
            String id = String.valueOf(regionId);
            db.beginTransaction();
            try {
                db.execSQL("DELETE FROM region_tiles WHERE region_id <> ?", new Object[]{id});
                db.execSQL("DELETE FROM region_resources WHERE region_id <> ?", new Object[]{id});
                db.execSQL("DELETE FROM regions WHERE id <> ?", new Object[]{id});
                db.execSQL("DELETE FROM tiles WHERE id NOT IN (SELECT tile_id FROM region_tiles)");
                db.execSQL("DELETE FROM resources WHERE id NOT IN (SELECT resource_id FROM region_resources)");
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            db.execSQL("VACUUM");
        } catch (RuntimeException schema) {
            throw new IOException(Text.get(R.string.link_area_db_unknown), schema);
        }
        Files.copy(copy.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        deleteTree(work);
    }

    /** Merges the regions of an exported file into the app's database. */
    static void merge(Context context, File file, Consumer<OfflineRegion[]> done, Consumer<String> failed) {
        manager(context).mergeOfflineRegions(file.getPath(), new OfflineManager.MergeOfflineRegionsCallback() {
            @Override public void onMerge(OfflineRegion[] regions) { file.delete(); done.accept(regions); }
            @Override public void onError(String message) { file.delete(); failed.accept(message); }
        });
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
