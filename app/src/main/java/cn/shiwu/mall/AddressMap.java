package cn.shiwu.mall;

import android.content.Context;
import android.view.MotionEvent;
import android.view.ViewGroup;
import com.amap.api.maps.AMap;
import com.amap.api.maps.CameraUpdateFactory;
import com.amap.api.maps.CoordinateConverter;
import com.amap.api.maps.MapsInitializer;
import com.amap.api.maps.TextureMapView;
import com.amap.api.maps.model.BitmapDescriptorFactory;
import com.amap.api.maps.model.LatLng;
import com.amap.api.maps.model.Marker;
import com.amap.api.maps.model.MarkerOptions;

/** Owns the map SDK view for one address sheet. Selection is stored in WGS84 by GeoMap. */
final class AddressMap {
    final TextureMapView view;
    private final AMap map;
    private final CoordinateConverter converter;
    private Marker marker;
    private boolean resumed;

    AddressMap(Context context) {
        Context app = context.getApplicationContext();
        MapsInitializer.updatePrivacyShow(app, true, true);
        MapsInitializer.updatePrivacyAgree(app, true);
        converter = new CoordinateConverter(app).from(CoordinateConverter.CoordType.GPS);
        view = new TextureMapView(context);
        try {
            view.onCreate(null);
            map = view.getMap();
            map.getUiSettings().setZoomControlsEnabled(false);
            map.getUiSettings().setRotateGesturesEnabled(false);
            map.getUiSettings().setTiltGesturesEnabled(false);
            map.setOnMapTouchListener(event -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN)
                    view.getParent().requestDisallowInterceptTouchEvent(true);
            });
        } catch (RuntimeException | LinkageError e) {
            view.onDestroy();
            throw e;
        }
    }

    void listen(Runnable ready, AMap.OnMapClickListener pick) {
        map.setOnMapLoadedListener(ready::run);
        map.setOnMapClickListener(pick);
    }

    void move(double latitude, double longitude, int zoom) {
        LatLng point = toMap(new LatLng(latitude, longitude));
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(point, zoom));
        if (zoom <= 4) return;
        if (marker == null) {
            marker = map.addMarker(new MarkerOptions().position(point)
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE)));
        } else {
            marker.setPosition(point);
        }
    }

    LatLng toMap(LatLng point) {
        if (!CoordinateConverter.isAMapDataAvailable(point.latitude, point.longitude)) return point;
        LatLng converted = converter.coord(point).convert();
        return converted == null ? point : converted;
    }

    LatLng toWgs84(LatLng point) {
        // Invert the SDK's forward transform for a point picked on the map.
        LatLng estimate = point;
        for (int i = 0; i < 4; i++) {
            LatLng projected = toMap(estimate);
            estimate = new LatLng(estimate.latitude + point.latitude - projected.latitude,
                estimate.longitude + point.longitude - projected.longitude);
        }
        return estimate;
    }

    void resume() {
        if (resumed) return;
        view.onResume();
        resumed = true;
    }

    void pause() {
        if (!resumed) return;
        resumed = false;
        view.onPause();
    }

    void destroy() {
        pause();
        view.onDestroy();
        if (view.getParent() instanceof ViewGroup parent) parent.removeView(view);
    }
}
