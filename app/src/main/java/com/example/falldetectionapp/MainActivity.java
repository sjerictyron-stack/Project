package com.example.falldetectionapp;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.util.TypedValue;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.content.ContextCompat;

import java.io.IOException;

import fi.iki.elonen.NanoHTTPD;

public class MainActivity extends AppCompatActivity {

    // --- CONFIGURATION ---
    private static final int SERVER_PORT = 8080;

    private ConstraintLayout parentLayout;
    private LinearLayout statusBackground;
    private TextView statusText;
    private TextView cameraUrlText;
    private WebView cameraWebView;
    private Button btnStopAlert, btnTestAlert, btnRefreshCamera, btnSettings;

    private FallServer server;
    private Ringtone alarmRingtone;
    private Vibrator vibrator;
    private boolean isAlertActive = false;
    private SharedPreferences sharedPreferences;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize SharedPreferences
        sharedPreferences = getSharedPreferences("FallDetectionApp", Context.MODE_PRIVATE);

        // Initialize UI
        parentLayout = findViewById(R.id.parentLayout);
        statusBackground = findViewById(R.id.statusBackground);
        statusText = findViewById(R.id.statusText);
        cameraUrlText = findViewById(R.id.cameraUrlText);
        cameraWebView = findViewById(R.id.cameraWebView);
        btnStopAlert = findViewById(R.id.btnStopAlert);
        btnTestAlert = findViewById(R.id.btnTestAlert);
        btnRefreshCamera = findViewById(R.id.btnRefreshCamera);
        btnSettings = findViewById(R.id.btnSettings);

        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        
        setupWebView();
        prepareAlarm();
        startServer();

        // Listeners
        btnStopAlert.setOnClickListener(v -> stopAlert());
        btnTestAlert.setOnClickListener(v -> triggerAlert());
        btnRefreshCamera.setOnClickListener(v -> cameraWebView.reload());
        btnSettings.setOnClickListener(v -> openSettings());
    }

    private void setupWebView() {
        WebSettings webSettings = cameraWebView.getSettings();
        webSettings.setJavaScriptEnabled(true);
        webSettings.setUseWideViewPort(true);
        webSettings.setLoadWithOverviewMode(true);
        cameraWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                statusText.setText("Stream error: check ESP32 IP, port, or firmware");
                Toast.makeText(MainActivity.this, "Stream not found. Verify ESP32 stream settings.", Toast.LENGTH_LONG).show();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                super.onReceivedHttpError(view, request, errorResponse);
                statusText.setText("HTTP error: " + errorResponse.getStatusCode() + " on stream");
                Toast.makeText(MainActivity.this, "ESP32 stream returned " + errorResponse.getStatusCode(), Toast.LENGTH_LONG).show();
            }
        });

        // Load ESP32 IP, port, and stream path from SharedPreferences
        String espIP = sharedPreferences.getString("ESP32_IP", "10.109.52.2");
        String espPort = sharedPreferences.getString("ESP32_PORT", "81");
        String streamPath = sharedPreferences.getString("ESP32_STREAM_PATH", "/stream");
        if (!streamPath.startsWith("/")) {
            streamPath = "/" + streamPath;
        }
        String cameraUrl = "http://" + espIP + ":" + espPort + streamPath;
        cameraUrlText.setText("Stream URL: " + cameraUrl);
        cameraWebView.loadUrl(cameraUrl);
    }

    /**
     * Open Settings Activity
     */
    private void openSettings() {
        Intent intent = new Intent(MainActivity.this, SettingsActivity.class);
        startActivity(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Reload camera with potentially updated ESP32 IP
        setupWebView();
    }

    private void prepareAlarm() {
        Uri alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (alarmUri == null) {
            alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        }
        alarmRingtone = RingtoneManager.getRingtone(this, alarmUri);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            alarmRingtone.setLooping(true);
        }
    }

    private void startServer() {
        server = new FallServer(SERVER_PORT);
        try {
            server.start();
        } catch (IOException e) {
            e.printStackTrace();
            Toast.makeText(this, "Failed to start server", Toast.LENGTH_SHORT).show();
        }
    }

    private void triggerAlert() {
        if (isAlertActive) return;
        isAlertActive = true;

        runOnUiThread(() -> {
            int errorColor = ContextCompat.getColor(this, R.color.md_theme_light_error);
            int onErrorColor = ContextCompat.getColor(this, R.color.md_theme_light_on_error);
            int errorContainerColor = ContextCompat.getColor(this, R.color.md_theme_light_error_container);

            // UI Changes
            parentLayout.setBackgroundColor(errorContainerColor);
            statusBackground.setBackgroundColor(errorColor);
            statusText.setText("FALL DETECTED!");
            statusText.setTextColor(onErrorColor);
            btnStopAlert.setVisibility(View.VISIBLE);
            btnTestAlert.setVisibility(View.GONE);
            btnSettings.setVisibility(View.GONE);

            // Hardware Alerts
            if (alarmRingtone != null) alarmRingtone.play();
            if (vibrator != null) {
                long[] pattern = {0, 500, 500};
                vibrator.vibrate(pattern, 0);
            }
            
            Toast.makeText(MainActivity.this, "ALERT: Fall detected!", Toast.LENGTH_LONG).show();
        });
    }

    private void stopAlert() {
        isAlertActive = false;
        
        int backgroundColor = ContextCompat.getColor(this, R.color.md_theme_light_background);
        int primaryContainerColor = ContextCompat.getColor(this, R.color.md_theme_light_primary_container);
        int onPrimaryContainerColor = ContextCompat.getColor(this, R.color.md_theme_light_on_primary_container);
        
        // Reset UI
        parentLayout.setBackgroundColor(backgroundColor);
        statusBackground.setBackgroundColor(primaryContainerColor);
        statusText.setText("System Status: Waiting for signal...");
        statusText.setTextColor(onPrimaryContainerColor);
        btnStopAlert.setVisibility(View.GONE);
        btnTestAlert.setVisibility(View.VISIBLE);
        btnSettings.setVisibility(View.VISIBLE);

        // Stop Hardware Alerts
        if (alarmRingtone != null && alarmRingtone.isPlaying()) alarmRingtone.stop();
        if (vibrator != null) vibrator.cancel();
    }

    /**
     * Get color from theme attribute
     */
    private int getThemeColor(int attrId) {
        TypedValue typedValue = new TypedValue();
        getTheme().resolveAttribute(attrId, typedValue, true);
        return typedValue.data;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (server != null) server.stop();
        if (alarmRingtone != null) alarmRingtone.stop();
        if (vibrator != null) vibrator.cancel();
    }

    private class FallServer extends NanoHTTPD {
        public FallServer(int port) {
            super(port);
        }

        @Override
        public Response serve(IHTTPSession session) {
            if ("/fall".equals(session.getUri())) {
                triggerAlert();
                return newFixedLengthResponse("Alert Received");
            }
            return newFixedLengthResponse("Server Running...");
        }
    }
}
