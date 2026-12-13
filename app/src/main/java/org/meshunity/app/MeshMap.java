// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.location.Location;
import android.widget.FrameLayout;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.offline.OfflineManager;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonOptions;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import static org.maplibre.android.style.expressions.Expression.all;
import static org.maplibre.android.style.expressions.Expression.color;
import static org.maplibre.android.style.expressions.Expression.eq;
import static org.maplibre.android.style.expressions.Expression.get;
import static org.maplibre.android.style.expressions.Expression.has;
import static org.maplibre.android.style.expressions.Expression.literal;
import static org.maplibre.android.style.expressions.Expression.not;
import static org.maplibre.android.style.expressions.Expression.step;

/**
 * Mesh map on MapLibre with OpenFreeMap vector tiles (no API key). Radio nodes are round icons by network and
 * kind; nearby nodes merge into numbered circles (as on meshmap.net); links heard directly are purple lines (as
 * in MeshCore Open); a message path is an orange line with numbered stops. Nodes known only from the internet
 * maps are smaller markers. Offline areas are MapLibre offline regions of the current style (see MapAreas).
 */
final class MeshMap extends FrameLayout {
    static final String ATTRIBUTION = "© OpenFreeMap © OpenMapTiles © OpenStreetMap";
    /** Styles of OpenFreeMap: id and title. */
    static final String[][] STYLES = {{"liberty", "Liberty · claro"}, {"bright", "Bright · colorido"},
            {"positron", "Positron · claro suave"}, {"dark", "Dark · escuro"}, {"fiord", "Fiord · azulado"}};

    static String styleUrl(String id) { return "https://tiles.openfreemap.org/styles/" + id; }

    static final class Link {
        final double lat1, lon1, lat2, lon2;
        Link(double lat1, double lon1, double lat2, double lon2) {
            this.lat1 = lat1; this.lon1 = lon1; this.lat2 = lat2; this.lon2 = lon2;
        }
    }

    static final class RoutePoint {
        final double lat, lon;
        final String label;
        RoutePoint(double lat, double lon, String label) { this.lat = lat; this.lon = lon; this.label = label; }
        boolean hasPosition() { return Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && !(lat == 0 && lon == 0); }
    }

    /** A node published on an internet map (meshmap.net, map.meshcore.dev), not heard by the own radios. */
    static final class Remote {
        final Wire.Network net;
        final String id, name, detail;
        final double lat, lon;
        final long seen;
        final int kind;

        Remote(Wire.Network net, String id, String name, String detail, double lat, double lon, long seen, int kind) {
            this.net = net; this.id = id; this.name = name; this.detail = detail;
            this.lat = lat; this.lon = lon; this.seen = seen; this.kind = kind;
        }

        String key() { return "r:" + net.name() + ":" + id; }
    }

    Predicate<Store.Node> online = node -> true;
    Consumer<Store.Node> nodeSelected = node -> { };
    Consumer<Remote> remoteSelected = remote -> { };
    Consumer<Location> locationSelected = fix -> { };
    Consumer<CameraPosition> cameraIdle = position -> { };
    Runnable emptyTap = () -> { };
    /** Index (in the route list) of the route stop that was tapped. */
    Consumer<Integer> routeStopSelected = index -> { };
    /** The shared location on the map (a chat's location card) was tapped. */
    Consumer<RoutePoint> placeSelected = place -> { };

    private static final String NODES = "mu-nodes", LINKS = "mu-links", ROUTE = "mu-route", STOPS = "mu-stops", ME = "mu-me", PLACE = "mu-place";
    private static final String L_LINKS = "mu-links-line", L_ROUTE = "mu-route-line", L_CLUSTER = "mu-clusters",
            L_COUNT = "mu-cluster-count", L_PICK = "mu-picked", L_ICONS = "mu-icons", L_NAMES = "mu-names",
            L_STOPS = "mu-stops-dot", L_STOP_NAMES = "mu-stops-name", L_ME = "mu-me-dot", L_ME_HALO = "mu-me-halo",
            L_PLACE = "mu-place-pin";

    private final MapView view;
    private final float density;
    private MapLibreMap map;
    private Style style;
    private String styleId = "liberty";
    private boolean dark = true, labels = true, created, started, resumed, destroyed, framed;
    private int meshtasticColor = 0xff67ea94, meshCoreColor = 0xff00e5ff, accentColor = 0xff00e5ff;
    private List<Store.Node> nodes = Collections.emptyList();
    private Set<String> selves = Collections.emptySet();
    private List<Remote> remotes = Collections.emptyList();
    private final Map<String, Store.Node> nodeByKey = new HashMap<>();
    private final Map<String, Remote> remoteByKey = new HashMap<>();
    private List<Link> links = Collections.emptyList();
    private List<RoutePoint> route = Collections.emptyList();
    /** Message-path look: dashed blue line with arrows and coloured ends, instead of the plain orange path. */
    private boolean pathLook;
    private Location myLocation;
    private RoutePoint place;
    private String selected = "";
    private final List<Runnable> pending = new ArrayList<>();

    MeshMap(Context context, String styleId, CameraPosition camera) {
        super(context);
        MapLibre.getInstance(context.getApplicationContext());
        density = context.getResources().getDisplayMetrics().density;
        if (styleId != null) this.styleId = styleId;
        view = new MapView(context);
        addView(view, new LayoutParams(-1, -1));
        view.onCreate(null);
        created = true;
        view.getMapAsync(ready -> {
            map = ready;
            map.getUiSettings().setLogoEnabled(false);
            map.getUiSettings().setAttributionEnabled(false);
            map.getUiSettings().setCompassMargins(0, (int) (70 * density), (int) (12 * density), 0);
            map.setMinZoomPreference(1);
            if (camera != null) {
                map.setCameraPosition(camera);
                framed = true;
            } else map.setCameraPosition(new CameraPosition.Builder().target(new LatLng(-15, -50)).zoom(2.5).build());
            map.addOnMapClickListener(this::tap);
            map.addOnCameraIdleListener(() -> { if (map != null) cameraIdle.accept(map.getCameraPosition()); });
            loadStyle();
        });
    }

    // ---- Lifecycle, forwarded by the activity ----

    void start() { if (created && !started && !destroyed) { view.onStart(); started = true; } }
    void resume() { start(); if (started && !resumed) { view.onResume(); resumed = true; } }
    void pause() { if (resumed) { view.onPause(); resumed = false; } }
    void stop() { pause(); if (started) { view.onStop(); started = false; } }
    void lowMemory() { if (!destroyed) view.onLowMemory(); }

    void destroy() {
        if (destroyed) return;
        stop();
        view.onDestroy();
        destroyed = true;
        map = null;
        style = null;
    }

    // ---- Style ----

    String styleId() { return styleId; }
    String styleUrl() { return styleUrl(styleId); }

    void setStyle(String id) {
        if (id == null || id.equals(styleId)) return;
        styleId = id;
        loadStyle();
    }

    private void loadStyle() {
        if (map == null) return;
        style = null;
        map.setStyle(new Style.Builder().fromUri(styleUrl()), loaded -> {
            style = loaded;
            buildLayers(loaded);
            refreshAll();
            List<Runnable> work = new ArrayList<>(pending);
            pending.clear();
            for (Runnable task : work) task.run();
        });
    }

    /** Colors from the app theme. The base map keeps the chosen style; the labels follow it. */
    void theme(boolean darkTheme, int meshtastic, int meshCore, int accent) {
        boolean changed = dark != darkTheme || meshtasticColor != meshtastic || meshCoreColor != meshCore || accentColor != accent;
        dark = darkTheme; meshtasticColor = meshtastic; meshCoreColor = meshCore; accentColor = accent;
        if (changed && style != null) loadStyle();
    }

    private boolean darkBase() { return styleId.equals("dark") || styleId.equals("fiord"); }

    private void buildLayers(Style s) {
        addIcons(s);
        s.addSource(new GeoJsonSource(LINKS, FeatureCollection.fromFeatures(new ArrayList<>())));
        s.addSource(new GeoJsonSource(ROUTE, FeatureCollection.fromFeatures(new ArrayList<>())));
        s.addSource(new GeoJsonSource(STOPS, FeatureCollection.fromFeatures(new ArrayList<>())));
        s.addSource(new GeoJsonSource(ME, FeatureCollection.fromFeatures(new ArrayList<>())));
        s.addSource(new GeoJsonSource(PLACE, FeatureCollection.fromFeatures(new ArrayList<>())));
        s.addSource(new GeoJsonSource(NODES, FeatureCollection.fromFeatures(new ArrayList<>()),
                new GeoJsonOptions().withCluster(true).withClusterRadius(46).withClusterMaxZoom(12)));

        int purple = darkBase() ? 0xffa78bfa : 0xff7c3aed;
        s.addLayer(new LineLayer(L_LINKS, LINKS).withProperties(PropertyFactory.lineColor(purple),
                PropertyFactory.lineWidth(2.4f), PropertyFactory.lineOpacity(.85f), PropertyFactory.lineCap(Property.LINE_CAP_ROUND)));
        LineLayer routeLine = new LineLayer(L_ROUTE, ROUTE).withProperties(PropertyFactory.lineColor(pathLook ? 0xff2563eb : 0xfff59e0b),
                PropertyFactory.lineWidth(pathLook ? 3.5f : 4.5f), PropertyFactory.lineOpacity(.95f), PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND));
        if (pathLook) routeLine.setProperties(PropertyFactory.lineDasharray(new Float[]{2f, 1.6f}));
        s.addLayer(routeLine);
        if (pathLook) s.addLayer(new SymbolLayer(L_ROUTE + "-arrows", ROUTE).withProperties(
                PropertyFactory.symbolPlacement(Property.SYMBOL_PLACEMENT_LINE), PropertyFactory.symbolSpacing(70f),
                PropertyFactory.textField(">"), PropertyFactory.textFont(new String[]{"Noto Sans Bold"}), PropertyFactory.textSize(18f),
                PropertyFactory.textColor(0xff2563eb), PropertyFactory.textHaloColor(0xffffffff), PropertyFactory.textHaloWidth(1.2f),
                PropertyFactory.textKeepUpright(false), PropertyFactory.textRotationAlignment(Property.TEXT_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.textAllowOverlap(true)));

        // Clusters as on meshmap.net: green up to 10 nodes, yellow up to 50, orange beyond, with a soft ring.
        Expression clusterColor = step(get("point_count"), color(0xff9be27a), Expression.stop(10, color(0xfff2d544)), Expression.stop(50, color(0xfff59e42)));
        CircleLayer clusters = new CircleLayer(L_CLUSTER, NODES);
        clusters.setFilter(has("point_count"));
        clusters.setProperties(PropertyFactory.circleColor(clusterColor),
                PropertyFactory.circleRadius(step(get("point_count"), literal(15f), Expression.stop(10, 19f), Expression.stop(50, 24f))),
                PropertyFactory.circleOpacity(.92f), PropertyFactory.circleStrokeColor(clusterColor),
                PropertyFactory.circleStrokeWidth(6f), PropertyFactory.circleStrokeOpacity(.35f));
        s.addLayer(clusters);
        SymbolLayer count = new SymbolLayer(L_COUNT, NODES);
        count.setFilter(has("point_count"));
        count.setProperties(PropertyFactory.textField(Expression.toString(get("point_count"))),
                PropertyFactory.textFont(new String[]{"Noto Sans Bold"}), PropertyFactory.textSize(13f),
                PropertyFactory.textColor(0xff1f2937), PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true));
        s.addLayer(count);

        CircleLayer picked = new CircleLayer(L_PICK, NODES);
        picked.setFilter(all(not(has("point_count")), eq(get("key"), literal(selected))));
        picked.setProperties(PropertyFactory.circleRadius(25f), PropertyFactory.circleColor(accentColor),
                PropertyFactory.circleOpacity(.3f), PropertyFactory.circleStrokeColor(accentColor), PropertyFactory.circleStrokeWidth(2f));
        s.addLayer(picked);

        SymbolLayer icons = new SymbolLayer(L_ICONS, NODES);
        icons.setFilter(not(has("point_count")));
        icons.setProperties(PropertyFactory.iconImage(get("icon")), PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true), PropertyFactory.iconOpacity(get("alpha")));
        s.addLayer(icons);

        SymbolLayer names = new SymbolLayer(L_NAMES, NODES);
        names.setFilter(all(not(has("point_count")), eq(get("src"), literal("local"))));
        names.setMinZoom(8.5f);
        names.setProperties(PropertyFactory.textField(get("name")), PropertyFactory.textFont(new String[]{"Noto Sans Bold"}),
                PropertyFactory.textSize(12f), PropertyFactory.textOffset(new Float[]{0f, 1.7f}),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP), PropertyFactory.textOptional(true),
                PropertyFactory.textColor(darkBase() ? 0xfff3f4f6 : 0xff111827),
                PropertyFactory.textHaloColor(darkBase() ? 0xd9111827 : 0xe6ffffff), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.visibility(labels ? Property.VISIBLE : Property.NONE));
        s.addLayer(names);

        s.addLayer(new CircleLayer(L_STOPS, STOPS).withProperties(PropertyFactory.circleRadius(pathLook ? 9f : 7f),
                PropertyFactory.circleColor(pathLook ? Expression.toColor(get("color")) : color(0xfff59e0b)),
                PropertyFactory.circleStrokeColor(pathLook ? 0xff5f6670 : 0xffffffff), PropertyFactory.circleStrokeWidth(pathLook ? 1.5f : 2f)));
        if (pathLook) s.addLayer(new SymbolLayer(L_STOPS + "-number", STOPS).withProperties(PropertyFactory.textField(get("number")),
                PropertyFactory.textFont(new String[]{"Noto Sans Bold"}), PropertyFactory.textSize(11f),
                PropertyFactory.textColor(Expression.toColor(get("ink"))), PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true)));
        s.addLayer(new SymbolLayer(L_STOP_NAMES, STOPS).withProperties(PropertyFactory.textField(get("label")),
                PropertyFactory.textFont(new String[]{"Noto Sans Bold"}), PropertyFactory.textSize(12f),
                PropertyFactory.textOffset(new Float[]{0f, -1.6f}), PropertyFactory.textAnchor(Property.TEXT_ANCHOR_BOTTOM),
                PropertyFactory.textColor(pathLook ? 0xff1c1e21 : 0xff92400e), PropertyFactory.textHaloColor(0xf2ffffff), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textAllowOverlap(true)));

        s.addLayer(new CircleLayer(L_ME_HALO, ME).withProperties(PropertyFactory.circleRadius(18f),
                PropertyFactory.circleColor(0xff3b82f6), PropertyFactory.circleOpacity(.22f)));
        s.addLayer(new CircleLayer(L_ME, ME).withProperties(PropertyFactory.circleRadius(8f),
                PropertyFactory.circleColor(0xff3b82f6), PropertyFactory.circleStrokeColor(0xffffffff), PropertyFactory.circleStrokeWidth(3f)));
        s.addLayer(new SymbolLayer(L_PLACE, PLACE).withProperties(PropertyFactory.iconImage("mu-place"),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM), PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true), PropertyFactory.textField(get("label")),
                PropertyFactory.textFont(new String[]{"Noto Sans Bold"}), PropertyFactory.textSize(13f),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_TOP), PropertyFactory.textOffset(new Float[]{0f, 0.3f}),
                PropertyFactory.textColor(darkBase() ? 0xfff3f4f6 : 0xff111827),
                PropertyFactory.textHaloColor(darkBase() ? 0xd9111827 : 0xe6ffffff), PropertyFactory.textHaloWidth(1.6f),
                PropertyFactory.textAllowOverlap(true)));
    }

    /** Round markers: network color (grey when silent), white ring, kind glyph; smaller ones for internet nodes. */
    private void addIcons(Style s) {
        s.addImage("mu-place", placePin());
        int[] kinds = {Store.KIND_CLIENT, Store.KIND_ROUTER, Store.KIND_TRACKER};
        for (Wire.Network net : Wire.Network.values()) {
            int color = net == Wire.Network.MESHTASTIC ? meshtasticColor : meshCoreColor;
            for (int kind : kinds) {
                s.addImage(icon(net, kind, "on"), marker(color, kind, 34, false));
                s.addImage(icon(net, kind, "off"), marker(0xff8a94a3, kind, 30, false));
                s.addImage(icon(net, kind, "self"), marker(color, kind, 38, true));
                s.addImage(icon(net, kind, "web"), marker(color, kind, 22, false));
            }
        }
    }

    /**
     * Pin of a shared location: an inverted drop (as on common map apps) in the accent colour, white outline and
     * white centre dot; its tip, at the bottom centre of the bitmap, sits on the point (icon anchor bottom).
     */
    private Bitmap placePin() {
        // Drawn in a 40 x 52 unit box, scaled so the drop is 32 dp wide.
        float unit = 0.8f * density, pad = 2 * density;
        Bitmap bitmap = Bitmap.createBitmap(Math.round(40 * unit + 2 * pad), Math.round(52 * unit + pad), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        android.graphics.Path drop = new android.graphics.Path();
        drop.moveTo(20, 50);
        drop.cubicTo(20, 50, 4, 31, 4, 19);
        drop.arcTo(new RectF(4, 3, 36, 35), 180, 180, false);
        drop.cubicTo(36, 31, 20, 50, 20, 50);
        drop.close();
        android.graphics.Matrix scale = new android.graphics.Matrix();
        scale.setScale(unit, unit);
        scale.postTranslate(pad, 0);
        drop.transform(scale);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.save();
        canvas.translate(0, density);
        paint.setColor(0x44000000);
        canvas.drawPath(drop, paint);
        canvas.restore();
        paint.setColor(accentColor);
        canvas.drawPath(drop, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.4f * unit);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(0xffffffff);
        canvas.drawPath(drop, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(pad + 20 * unit, 19 * unit, 6.5f * unit, paint);
        return bitmap;
    }
    private static String icon(Wire.Network net, int kind, String state) { return "mu-" + net.name() + "-" + kind + "-" + state; }

    private Bitmap marker(int fill, int kind, int sizeDp, boolean self) {
        int size = Math.round(sizeDp * density), pad = Math.round(3 * density);
        Bitmap bitmap = Bitmap.createBitmap(size + 2 * pad, size + 2 * pad, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float c = pad + size / 2f, r = size / 2f;
        paint.setColor(0x55000000);
        canvas.drawCircle(c, c + density, r, paint);
        paint.setColor(self ? accentColor : 0xffffffff);
        canvas.drawCircle(c, c, r, paint);
        paint.setColor(fill);
        canvas.drawCircle(c, c, r - (self ? 3.5f : 2.2f) * density, paint);
        if (sizeDp >= 26) {
            int glyph = kind == Store.KIND_ROUTER ? R.drawable.ic_antenna : kind == Store.KIND_TRACKER ? R.drawable.ic_gps : R.drawable.ic_device;
            Drawable drawable = getContext().getDrawable(glyph);
            if (drawable != null) {
                drawable = drawable.mutate();
                drawable.setTint(dark(fill) ? 0xffffffff : 0xff10202a);
                int g = Math.round(r * 1.05f);
                drawable.setBounds(Math.round(c - g / 2f), Math.round(c - g / 2f), Math.round(c + g / 2f), Math.round(c + g / 2f));
                drawable.draw(canvas);
            }
        }
        return bitmap;
    }

    private static boolean dark(int color) {
        int r = (color >> 16) & 0xff, g = (color >> 8) & 0xff, b = color & 0xff;
        return r * 0.299 + g * 0.587 + b * 0.114 < 150;
    }

    // ---- Data ----

    void setNodes(List<Store.Node> values, Set<String> ownRadios) {
        nodes = new ArrayList<>(values);
        selves = new HashSet<>(ownRadios);
        refreshNodes();
        if (!framed && map != null) {
            List<Store.Node> placed = new ArrayList<>();
            for (Store.Node node : nodes) if (node.hasPosition() && !(node.lat == 0 && node.lon == 0)) placed.add(node);
            if (!placed.isEmpty()) { framed = true; fit(placed); }
        }
    }

    void setRemotes(List<Remote> values) {
        remotes = values == null ? Collections.emptyList() : new ArrayList<>(values);
        refreshNodes();
    }

    int remoteCount() { return remotes.size(); }

    void setLinks(List<Link> values) {
        links = new ArrayList<>(values);
        refreshLinks();
    }

    void setLabels(boolean show) {
        labels = show;
        if (style == null) return;
        Layer layer = style.getLayer(L_NAMES);
        if (layer != null) layer.setProperties(PropertyFactory.visibility(show ? Property.VISIBLE : Property.NONE));
    }

    void select(Store.Node node) {
        selected = node == null ? "" : key(node);
        refreshSelection();
    }

    void setRoute(List<RoutePoint> points) {
        route = points == null ? Collections.emptyList() : new ArrayList<>(points);
        refreshRoute();
        List<LatLng> placed = new ArrayList<>();
        for (RoutePoint point : route) if (point.hasPosition()) placed.add(new LatLng(point.lat, point.lon));
        if (!placed.isEmpty()) whenReady(() -> frame(placed, 14));
    }

    boolean hasRoute() { return !route.isEmpty(); }

    /** Draws the route as a message path: dashed line with arrows, origin green, relays numbered, destination blue. */
    void usePathLook() {
        if (pathLook) return;
        pathLook = true;
        if (style != null) loadStyle();
    }

    static String key(Store.Node node) { return node.net.name() + ":" + node.id; }

    // ---- Camera ----

    void center(Store.Node node) {
        if (!node.hasPosition()) return;
        whenReady(() -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(node.lat, node.lon),
                Math.max(map.getCameraPosition().zoom, 13)), 700));
    }

    void centerOn(double lat, double lon, double zoom) {
        whenReady(() -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lon), zoom), 700));
    }

    /** Marks a shared location (pin with its name) and moves the camera there. */
    void showPlace(double lat, double lon, String label) {
        place = new RoutePoint(lat, lon, label);
        framed = true;
        whenReady(() -> {
            refreshPlace();
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(lat, lon), Math.max(map.getCameraPosition().zoom, 15)), 700);
        });
    }

    void clearPlace() {
        place = null;
        refreshPlace();
    }

    void showMyLocation(Location fix) {
        myLocation = fix;
        refreshMe();
        whenReady(() -> map.animateCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(fix.getLatitude(), fix.getLongitude()),
                Math.max(map.getCameraPosition().zoom, 14)), 700));
    }

    boolean fit(List<Store.Node> values) {
        List<LatLng> placed = new ArrayList<>();
        for (Store.Node node : values) if (node.hasPosition() && !(node.lat == 0 && node.lon == 0)) placed.add(new LatLng(node.lat, node.lon));
        if (placed.isEmpty()) return false;
        whenReady(() -> frame(placed, 13));
        return true;
    }

    void fitBounds(LatLngBounds bounds) {
        whenReady(() -> map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, Math.round(48 * density)), 700));
    }

    private void frame(List<LatLng> points, double singleZoom) {
        if (map == null) return;
        if (points.size() == 1) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(points.get(0), Math.max(map.getCameraPosition().zoom, singleZoom)), 700);
            return;
        }
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        for (LatLng point : points) bounds.include(point);
        try {
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), Math.round(70 * density)), 700);
        } catch (RuntimeException samePoint) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(points.get(0), singleZoom), 700);
        }
    }

    void zoomBy(int amount) { whenReady(() -> map.animateCamera(CameraUpdateFactory.zoomBy(amount), 300)); }

    /** Area on screen and zoom, for downloading it; null before the map is ready. */
    LatLngBounds visibleBounds() { return map == null ? null : map.getProjection().getVisibleRegion().latLngBounds; }

    double zoom() { return map == null ? 0 : map.getCameraPosition().zoom; }

    /** Latitude and longitude at the centre of the map, or null before it is ready. */
    double[] cameraTarget() {
        if (map == null || map.getCameraPosition().target == null) return null;
        LatLng target = map.getCameraPosition().target;
        return new double[]{target.getLatitude(), target.getLongitude()};
    }

    CameraPosition camera() { return map == null ? null : map.getCameraPosition(); }

    static void clearCache(Context context, Consumer<String> done) {
        MapLibre.getInstance(context.getApplicationContext());
        OfflineManager.getInstance(context).clearAmbientCache(new OfflineManager.FileSourceCallback() {
            @Override public void onSuccess() { done.accept(null); }
            @Override public void onError(String message) { done.accept(message); }
        });
    }

    private void whenReady(Runnable task) {
        if (map != null && style != null) task.run();
        else pending.add(task);
    }

    // ---- Taps ----

    private boolean tap(LatLng point) {
        if (map == null || style == null) return false;
        PointF p = map.getProjection().toScreenLocation(point);
        float r = 14 * density;
        RectF box = new RectF(p.x - r, p.y - r, p.x + r, p.y + r);
        List<Feature> stopHit = map.queryRenderedFeatures(box, L_STOPS);
        if (!stopHit.isEmpty() && stopHit.get(0).hasProperty("index")) {
            routeStopSelected.accept(stopHit.get(0).getNumberProperty("index").intValue());
            return true;
        }
        if (place != null && !map.queryRenderedFeatures(new RectF(p.x - r, p.y - r * 2.5f, p.x + r, p.y + r), L_PLACE).isEmpty()) {
            placeSelected.accept(place);
            return true;
        }
        List<Feature> me = map.queryRenderedFeatures(box, L_ME);
        if (!me.isEmpty() && myLocation != null) { locationSelected.accept(myLocation); return true; }
        List<Feature> clusters = map.queryRenderedFeatures(box, L_CLUSTER);
        if (!clusters.isEmpty()) {
            Feature cluster = clusters.get(0);
            GeoJsonSource source = style.getSourceAs(NODES);
            double zoom = map.getCameraPosition().zoom + 2;
            if (source != null) try { zoom = source.getClusterExpansionZoom(cluster); } catch (RuntimeException ignored) { }
            Point center = (Point) cluster.geometry();
            if (center != null) map.animateCamera(CameraUpdateFactory.newLatLngZoom(
                    new LatLng(center.latitude(), center.longitude()), Math.min(18, zoom + .3)), 500);
            return true;
        }
        List<Feature> hit = map.queryRenderedFeatures(box, L_ICONS);
        if (!hit.isEmpty()) {
            String key = hit.get(0).getStringProperty("key");
            Store.Node node = key == null ? null : nodeByKey.get(key);
            if (node != null) { nodeSelected.accept(node); return true; }
            Remote remote = key == null ? null : remoteByKey.get(key);
            if (remote != null) { remoteSelected.accept(remote); return true; }
        }
        emptyTap.run();
        return false;
    }

    // ---- Sources ----

    private void refreshAll() {
        refreshNodes();
        refreshLinks();
        refreshRoute();
        refreshMe();
        refreshPlace();
        refreshSelection();
        setLabels(labels);
    }

    private void refreshNodes() {
        nodeByKey.clear();
        remoteByKey.clear();
        List<Feature> features = new ArrayList<>();
        Set<String> heard = new HashSet<>();
        for (Store.Node node : nodes) {
            if (!node.hasPosition() || node.lat == 0 && node.lon == 0) continue;
            String key = key(node);
            nodeByKey.put(key, node);
            heard.add(node.net.name() + ":" + node.id.toLowerCase(Locale.ROOT));
            boolean mine = selves.contains(key), live = online.test(node);
            Feature feature = Feature.fromGeometry(Point.fromLngLat(node.lon, node.lat));
            feature.addStringProperty("key", key);
            feature.addStringProperty("name", node.label());
            feature.addStringProperty("src", "local");
            feature.addStringProperty("icon", icon(node.net, kind(node.kind), mine ? "self" : live ? "on" : "off"));
            feature.addNumberProperty("alpha", mine || live ? 1f : .8f);
            features.add(feature);
        }
        for (Remote remote : remotes) {
            if (heard.contains(remote.net.name() + ":" + remote.id.toLowerCase(Locale.ROOT))) continue;
            remoteByKey.put(remote.key(), remote);
            Feature feature = Feature.fromGeometry(Point.fromLngLat(remote.lon, remote.lat));
            feature.addStringProperty("key", remote.key());
            feature.addStringProperty("name", remote.name);
            feature.addStringProperty("src", "web");
            feature.addStringProperty("icon", icon(remote.net, kind(remote.kind), "web"));
            feature.addNumberProperty("alpha", .85f);
            features.add(feature);
        }
        if (style == null) return;
        GeoJsonSource source = style.getSourceAs(NODES);
        if (source != null) source.setGeoJson(FeatureCollection.fromFeatures(features));
    }

    private static int kind(int kind) {
        return kind == Store.KIND_ROUTER || kind == Store.KIND_TRACKER ? kind : Store.KIND_CLIENT;
    }

    private void refreshLinks() {
        if (style == null) return;
        List<Feature> features = new ArrayList<>();
        for (Link link : links) {
            List<Point> line = new ArrayList<>();
            line.add(Point.fromLngLat(link.lon1, link.lat1));
            line.add(Point.fromLngLat(link.lon2, link.lat2));
            features.add(Feature.fromGeometry(LineString.fromLngLats(line)));
        }
        GeoJsonSource source = style.getSourceAs(LINKS);
        if (source != null) source.setGeoJson(FeatureCollection.fromFeatures(features));
    }

    private void refreshRoute() {
        if (style == null) return;
        List<Point> line = new ArrayList<>();
        List<Feature> stops = new ArrayList<>();
        int number = 0;
        for (RoutePoint point : route) {
            number++;
            if (!point.hasPosition()) continue;
            Point at = Point.fromLngLat(point.lon, point.lat);
            line.add(at);
            Feature stop = Feature.fromGeometry(at);
            String name = point.label.replaceFirst("^[^·]*·\\s*", "");
            boolean first = number == 1, last = number == route.size();
            stop.addStringProperty("label", pathLook ? name : number + " · " + name);
            stop.addNumberProperty("index", number - 1);
            stop.addStringProperty("number", first || last ? "" : String.valueOf(number - 1));
            stop.addStringProperty("color", first ? "#1f9a52" : last ? "#2563eb" : "#ffffff");
            stop.addStringProperty("ink", first || last ? "#ffffff" : "#1c1e21");
            stops.add(stop);
        }
        GeoJsonSource path = style.getSourceAs(ROUTE);
        if (path != null) path.setGeoJson(line.size() >= 2 ? FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(line)))
                : FeatureCollection.fromFeatures(new ArrayList<>()));
        GeoJsonSource dots = style.getSourceAs(STOPS);
        if (dots != null) dots.setGeoJson(FeatureCollection.fromFeatures(stops));
    }

    private void refreshMe() {
        if (style == null) return;
        GeoJsonSource source = style.getSourceAs(ME);
        if (source == null) return;
        source.setGeoJson(myLocation == null ? FeatureCollection.fromFeatures(new ArrayList<>())
                : FeatureCollection.fromFeature(Feature.fromGeometry(Point.fromLngLat(myLocation.getLongitude(), myLocation.getLatitude()))));
    }

    private void refreshPlace() {
        if (style == null) return;
        GeoJsonSource source = style.getSourceAs(PLACE);
        if (source == null) return;
        if (place == null) { source.setGeoJson(FeatureCollection.fromFeatures(new ArrayList<>())); return; }
        Feature pin = Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat));
        pin.addStringProperty("label", place.label);
        source.setGeoJson(FeatureCollection.fromFeature(pin));
    }

    private void refreshSelection() {
        if (style == null) return;
        Layer layer = style.getLayer(L_PICK);
        if (layer instanceof CircleLayer) ((CircleLayer) layer).setFilter(all(not(has("point_count")), eq(get("key"), literal(selected))));
    }
}
