package com.example.falldetectionapp;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends AppCompatActivity {

    private EditText espIPInput, espPortInput, espStreamPathInput, wifiSSIDInput, wifiPasswordInput;
    private Button btnSaveESPIP, btnTestESP32Connection, btnFindStreamEndpoint, btnScanWiFi, btnConnectWiFi, btnBack;
    private Spinner wifiNetworkSpinner;
    private TextView currentWiFi, settingsTitle, espResponseText;
    private WiFiUtils wifiUtils;
    private SharedPreferences sharedPreferences;
    private ArrayAdapter<String> networkAdapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        // Initialize UI
        espIPInput = findViewById(R.id.espIPInput);
        espPortInput = findViewById(R.id.espPortInput);
        espStreamPathInput = findViewById(R.id.espStreamPathInput);
        wifiPasswordInput = findViewById(R.id.wifiPasswordInput);
        btnSaveESPIP = findViewById(R.id.btnSaveESPIP);
        btnTestESP32Connection = findViewById(R.id.btnTestESP32Connection);
        btnFindStreamEndpoint = findViewById(R.id.btnFindStreamEndpoint);
        btnScanWiFi = findViewById(R.id.btnScanWiFi);
        btnConnectWiFi = findViewById(R.id.btnConnectWiFi);
        btnBack = findViewById(R.id.btnBack);
        wifiNetworkSpinner = findViewById(R.id.wifiNetworkSpinner);
        wifiSSIDInput = findViewById(R.id.wifiSSIDInput);
        espResponseText = findViewById(R.id.espResponseText);
        currentWiFi = findViewById(R.id.currentWiFi);
        settingsTitle = findViewById(R.id.settingsTitle);

        // Initialize utilities
        wifiUtils = new WiFiUtils(this);
        sharedPreferences = getSharedPreferences("FallDetectionApp", Context.MODE_PRIVATE);

        // Load saved ESP32 IP and port
        String savedESPIP = sharedPreferences.getString("ESP32_IP", "10.109.52.2");
        String savedESPPort = sharedPreferences.getString("ESP32_PORT", "80");
        String savedStreamPath = sharedPreferences.getString("ESP32_STREAM_PATH", "/stream");
        espIPInput.setText(savedESPIP);
        espPortInput.setText(savedESPPort);
        espStreamPathInput.setText(savedStreamPath);

        // Update current WiFi status
        updateCurrentWiFi();

        // Set button listeners
        btnSaveESPIP.setOnClickListener(v -> saveESPIP());
        btnTestESP32Connection.setOnClickListener(v -> testESP32Connection());
        btnFindStreamEndpoint.setOnClickListener(v -> findStreamEndpoint());
        btnScanWiFi.setOnClickListener(v -> scanWiFiNetworks());
        btnConnectWiFi.setOnClickListener(v -> sendWiFiCredentials());
        btnBack.setOnClickListener(v -> finish());
    }

    /**
     * Update current WiFi SSID display
     */
    private void updateCurrentWiFi() {
        String ssid = wifiUtils.getCurrentWiFiSSID();
        currentWiFi.setText(ssid);
    }

    /**
     * Save ESP32 IP to SharedPreferences
     */
    private void saveESPIP() {
        String espIP = espIPInput.getText().toString().trim();
        
        if (espIP.isEmpty()) {
            Toast.makeText(this, "Please enter ESP32 IP address", Toast.LENGTH_SHORT).show();
            return;
        }

        String espPort = espPortInput.getText().toString().trim();
        if (espPort.isEmpty()) {
            espPort = "80";
        }

        String streamPath = espStreamPathInput.getText().toString().trim();
        if (streamPath.isEmpty()) {
            streamPath = "/stream";
        }
        if (!streamPath.startsWith("/")) {
            streamPath = "/" + streamPath;
        }

        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString("ESP32_IP", espIP);
        editor.putString("ESP32_PORT", espPort);
        editor.putString("ESP32_STREAM_PATH", streamPath);
        editor.apply();

        Toast.makeText(this, "ESP32 saved: " + espIP + ":" + espPort, Toast.LENGTH_SHORT).show();
    }

    /**
     * Scan available WiFi networks
     */
    private static final int REQUEST_LOCATION_PERMISSION = 1001;

    private void scanWiFiNetworks() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                    REQUEST_LOCATION_PERMISSION);
            return;
        }

        Toast.makeText(this, "Scanning WiFi networks...", Toast.LENGTH_SHORT).show();
        
        new Thread(() -> {
            List<String> networks = wifiUtils.scanWiFiNetworks();
            
            runOnUiThread(() -> {
                if (networks.isEmpty()) {
                    Toast.makeText(SettingsActivity.this, "No WiFi networks found", Toast.LENGTH_SHORT).show();
                } else {
                    networkAdapter = new ArrayAdapter<>(
                            SettingsActivity.this,
                            android.R.layout.simple_spinner_item,
                            networks
                    );
                    networkAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                    wifiNetworkSpinner.setAdapter(networkAdapter);
                    Toast.makeText(SettingsActivity.this, "Found " + networks.size() + " networks", Toast.LENGTH_SHORT).show();
                }
            });
        }).start();
    }

    /**
     * Send WiFi credentials to ESP32
     */
    private void sendWiFiCredentials() {
        String selectedNetwork = getSelectedSSID();
        String password = wifiPasswordInput.getText().toString().trim();
        String espIP = espIPInput.getText().toString().trim();
        int espPort = getEspPort();

        if (selectedNetwork == null || selectedNetwork.isEmpty()) {
            Toast.makeText(this, "Please select or enter a WiFi SSID", Toast.LENGTH_SHORT).show();
            return;
        }

        if (password.isEmpty()) {
            Toast.makeText(this, "Please enter WiFi password", Toast.LENGTH_SHORT).show();
            return;
        }

        if (espIP.isEmpty()) {
            Toast.makeText(this, "Please enter ESP32 IP address", Toast.LENGTH_SHORT).show();
            return;
        }

        espResponseText.setText("Sending credentials to ESP32...");

        // Send credentials to ESP32 in background
        new Thread(() -> {
            try {
                String responseMessage = sendCredentialsToESP32(espIP, espPort, selectedNetwork, password);
                runOnUiThread(() -> {
                    Toast.makeText(SettingsActivity.this, "WiFi credentials sent to ESP32!", Toast.LENGTH_SHORT).show();
                    wifiPasswordInput.setText("");
                    espResponseText.setText(responseMessage);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    String message = "Error: " + e.getMessage();
                    Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    espResponseText.setText(message);
                });
            }
        }).start();
    }

    /**
     * Send WiFi credentials to ESP32 via HTTP POST
     */
    private String sendCredentialsToESP32(String espIP, int port, String ssid, String password) throws IOException {
        List<String> ipsToTry = new ArrayList<>();
        if (espIP != null && !espIP.isEmpty()) {
            ipsToTry.add(espIP);
        }
        if (!ipsToTry.contains("192.168.4.1")) {
            ipsToTry.add("192.168.4.1");
        }

        int[] portsToTry = {port, 80, 81};
        String lastError = null;

        for (String ip : ipsToTry) {
            for (int currentPort : portsToTry) {
                if (currentPort <= 0) continue;
                String url = "http://" + ip + ":" + currentPort + "/wifi";
                final String currentUrl = url;
                espResponseText.post(() -> espResponseText.setText("Trying URL: " + currentUrl));

                try {
                    String response = postFormToUrl(url, ssid, password);
                    saveDetectedEsp32Settings(ip, currentPort);
                    return "ESP32 response (" + currentUrl + "): " + response;
                } catch (IOException e) {
                    lastError = "Tried " + currentUrl + ": " + e.getMessage();
                }
            }
        }

        throw new IOException("Unable to reach ESP32 /wifi endpoint. " + (lastError != null ? lastError : "No response"));
    }

    private String postFormToUrl(String url, String ssid, String password) throws IOException {
        String formBody = buildFormBody(ssid, password);

        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        connection.setRequestProperty("Accept", "text/plain, text/html, application/json");
        connection.setDoOutput(true);
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(7000);

        byte[] input = formBody.getBytes(StandardCharsets.UTF_8);
        connection.setRequestProperty("Content-Length", String.valueOf(input.length));
        try (OutputStream os = connection.getOutputStream()) {
            os.write(input, 0, input.length);
            os.flush();
        }

        int responseCode = connection.getResponseCode();
        String responseBody = readResponseBody(connection);
        connection.disconnect();

        if (responseCode == HttpURLConnection.HTTP_OK || responseCode == HttpURLConnection.HTTP_CREATED) {
            return responseCode + "\n" + responseBody;
        } else {
            throw new IOException("Failed with HTTP " + responseCode + ". " + responseBody);
        }
    }

    private String readResponseBody(HttpURLConnection connection) {
        try (InputStream stream = connection.getResponseCode() < 400
                ? connection.getInputStream()
                : connection.getErrorStream()) {
            if (stream == null) {
                return "No response body";
            }
            StringBuilder sb = new StringBuilder();
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append('\n');
                }
            }
            return sb.toString().trim();
        } catch (IOException e) {
            return "Response read error: " + e.getMessage();
        }
    }

    private String buildFormBody(String ssid, String password) {
        try {
            return "ssid=" + URLEncoder.encode(ssid, StandardCharsets.UTF_8.name())
                    + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            return "ssid=" + ssid + "&password=" + password;
        }
    }

    private void findStreamEndpoint() {
        String espIP = espIPInput.getText().toString().trim();
        int espPort = getEspPort();
        if (espIP.isEmpty()) {
            espIP = "192.168.4.1";
        }

        final String targetIP = espIP;
        espResponseText.setText("Finding camera stream endpoint...");

        new Thread(() -> {
            try {
                String result = probeStreamEndpoint(targetIP, espPort);
                runOnUiThread(() -> {
                    Toast.makeText(SettingsActivity.this, "Stream endpoint found", Toast.LENGTH_SHORT).show();
                    espResponseText.setText(result);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    String message = "Stream endpoint not found: " + e.getMessage();
                    Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    espResponseText.setText(message);
                });
            }
        }).start();
    }

    private String probeStreamEndpoint(String espIP, int espPort) throws IOException {
        String[] paths = {"/stream", "/mjpeg", "/camera", "/video", "/video_feed", "/cam", "/jpg"};
        String lastError = null;

        for (String path : paths) {
            String url = "http://" + espIP + ":" + espPort + path;
            espResponseText.post(() -> espResponseText.setText("Trying stream URL: " + url));
            try {
                int code = checkUrl(url);
                if (code >= 200 && code < 400) {
                    saveStreamPath(path);
                    return "Stream endpoint found: " + url + " (HTTP " + code + ")";
                }
            } catch (IOException e) {
                lastError = "Tried " + url + ": " + e.getMessage();
            }
        }

        throw new IOException(lastError != null ? lastError : "No valid stream endpoint found");
    }

    private void saveStreamPath(String path) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString("ESP32_STREAM_PATH", path);
        editor.apply();
        runOnUiThread(() -> espStreamPathInput.setText(path));
    }

    private int getEspPort() {
        String portValue = espPortInput.getText().toString().trim();
        if (portValue.isEmpty()) {
            portValue = sharedPreferences.getString("ESP32_PORT", "80");
        }

        try {
            return Integer.parseInt(portValue);
        } catch (NumberFormatException e) {
            return 80;
        }
    }

    private void testESP32Connection() {
        String espIP = espIPInput.getText().toString().trim();
        final int espPort = getEspPort();

        if (espIP.isEmpty()) {
            espIP = "192.168.4.1";
        }

        final String testIP = espIP;
        espResponseText.setText("Testing ESP32 connection...");

        new Thread(() -> {
            try {
                String result = findReachableEsp32(testIP, espPort);
                runOnUiThread(() -> {
                    Toast.makeText(SettingsActivity.this, "ESP32 reachable", Toast.LENGTH_SHORT).show();
                    espResponseText.setText(result);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    String message = "Connection test failed: " + e.getMessage();
                    Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
                    espResponseText.setText(message);
                });
            }
        }).start();
    }

    private String findReachableEsp32(String espIP, int port) throws IOException {
        List<String> ipsToTry = new ArrayList<>();
        if (espIP != null && !espIP.isEmpty()) {
            ipsToTry.add(espIP);
        }
        if (!ipsToTry.contains("192.168.4.1")) {
            ipsToTry.add("192.168.4.1");
        }

        int[] portsToTry = {port, 80, 81};
        String lastError = null;

        for (String ip : ipsToTry) {
            for (int currentPort : portsToTry) {
                if (currentPort <= 0) continue;
                String url = "http://" + ip + ":" + currentPort + "/wifi";
                try {
                    int responseCode = checkUrl(url);
                    saveDetectedEsp32Settings(ip, currentPort);
                    return "ESP32 reachable at " + url + " (HTTP " + responseCode + ")";
                } catch (IOException e) {
                    lastError = "Tried " + url + ": " + e.getMessage();
                }
            }
        }

        throw new IOException(lastError != null ? lastError : "No reachable ESP32 endpoints found");
    }

    private int checkUrl(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlString).openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(3000);
        connection.connect();
        int code = connection.getResponseCode();
        connection.disconnect();
        return code;
    }

    private void saveDetectedEsp32Settings(String ip, int port) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString("ESP32_IP", ip);
        editor.putString("ESP32_PORT", String.valueOf(port));
        editor.apply();
        runOnUiThread(() -> {
            espIPInput.setText(ip);
            espPortInput.setText(String.valueOf(port));
        });
    }

    private String getSelectedSSID() {
        String manualSSID = wifiSSIDInput.getText().toString().trim();
        if (!manualSSID.isEmpty()) {
            return manualSSID;
        }
        Object selectedItem = wifiNetworkSpinner.getSelectedItem();
        return selectedItem != null ? selectedItem.toString().trim() : "";
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                scanWiFiNetworks();
            } else {
                Toast.makeText(this, "Location permission is required to scan WiFi networks.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateCurrentWiFi();
    }
}
