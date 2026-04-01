package com.example.proiecttodorandariusalerta;

import android.Manifest;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.telephony.SmsManager;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import java.util.ArrayList;
import java.util.Random;

public class MainActivity extends AppCompatActivity implements SensorEventListener, LocationListener {

    String NR_CONTACT = "5554";
    double[][] locatiiSigure = {{46.5363305, 24.5736326}, {46.54714599, 24.56862633}, {46.55365753, 24.57442474}};

    Button btnSOS, btnToggleInactivitate, btnToggleGeofence, btnToggleMeteo, btnStartTimer, btnStopTimer;
    ImageButton btnMic;
    EditText etMesajProgramat;
    Spinner spSecundeProgramate;

    LocationManager locationManager;
    SensorManager sensorManager;
    SpeechRecognizer speechRecognizer;
    boolean isListening = false, monitorizareInactivitate = false, geofenceActiv = false, meteoActiv = false;

    Handler hApel = new Handler(), hInactiv = new Handler(), hMeteo = new Handler(), hProg = new Handler(), hSOSCounter = new Handler();
    Runnable rInactiv, rMeteo, rProg, rSOSCounter;

    int sosSecondsLeft = 10;
    AlertDialog sosDialog;
    ScreenReceiver screenReceiver;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        createNotificationChannel();
        initUI();

        screenReceiver = new ScreenReceiver();
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenReceiver, filter);

        if (getIntent().getBooleanExtra("TRIGGER_SOS", false)) startSOSCountDown();

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        setupSpeechListener();
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    private void initUI() {
        btnSOS = findViewById(R.id.btnSOS);
        btnMic = findViewById(R.id.btnMic);
        btnToggleInactivitate = findViewById(R.id.btnToggleInactivitate);
        btnToggleGeofence = findViewById(R.id.btnToggleGeofence);
        btnToggleMeteo = findViewById(R.id.btnToggleMeteo);
        btnStartTimer = findViewById(R.id.btnStartTimer);
        btnStopTimer = findViewById(R.id.btnStopTimer);
        etMesajProgramat = findViewById(R.id.etMesajProgramat);
        spSecundeProgramate = findViewById(R.id.spSecundeProgramate);

        String[] timpi = {"10", "20", "30"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, timpi);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spSecundeProgramate.setAdapter(adapter);

        btnSOS.setOnClickListener(v -> startSOSCountDown());
        btnMic.setOnClickListener(v -> {
            isListening = !isListening;
            btnMic.setBackgroundColor(isListening ? 0xFFFF0000 : 0x00000000);
            if (isListening) startVoiceRecognition(); else speechRecognizer.stopListening();
        });
        btnMic.setOnLongClickListener(v -> { startSOSCountDown(); return true; });

        btnToggleGeofence.setOnClickListener(v -> {
            geofenceActiv = !geofenceActiv;
            btnToggleGeofence.setText(geofenceActiv ? "STOP GEOFENCING" : "START GEOFENCING");
        });

        btnToggleInactivitate.setOnClickListener(v -> {
            monitorizareInactivitate = !monitorizareInactivitate;
            btnToggleInactivitate.setText(monitorizareInactivitate ? "STOP MONITORIZARE" : "ACTIVARE MONITORIZARE");
            if (monitorizareInactivitate) reseteazaInactivitate();
        });

        btnToggleMeteo.setOnClickListener(v -> {
            meteoActiv = !meteoActiv;
            btnToggleMeteo.setText(meteoActiv ? "STOP MONITORIZARE METEO" : "VERIFICARE METEO");
            if (meteoActiv) pornesteMeteo();
        });

        btnStartTimer.setOnClickListener(v -> {
            String msg = etMesajProgramat.getText().toString();
            int sec = Integer.parseInt(spSecundeProgramate.getSelectedItem().toString());
            Toast.makeText(this, "Programat in " + sec + " sec", Toast.LENGTH_SHORT).show();
            rProg = () -> trimiteSMS(NR_CONTACT, "ALERTA PROGRAMATA: " + msg);
            hProg.postDelayed(rProg, (long) sec * 1000);
        });

        btnStopTimer.setOnClickListener(v -> { hProg.removeCallbacks(rProg); Toast.makeText(this, "Mesaj anulat!", Toast.LENGTH_SHORT).show(); });

        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        sensorManager.registerListener(this, sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_NORMAL);
        locationManager = (LocationManager) getSystemService(LOCATION_SERVICE);
    }

    public void startSOSCountDown() {
        if (sosDialog != null && sosDialog.isShowing()) return;
        sosSecondsLeft = 10;
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("ALERTA SOS").setMessage("Se trimite in 10 secunde...").setCancelable(false)
                .setNegativeButton("ANULEAZA", (d, w) -> hSOSCounter.removeCallbacks(rSOSCounter));
        sosDialog = b.create(); sosDialog.show();

        rSOSCounter = new Runnable() {
            @Override public void run() {
                sosSecondsLeft--;
                if (sosSecondsLeft > 0) { sosDialog.setMessage("Se trimite in " + sosSecondsLeft + " secunde..."); hSOSCounter.postDelayed(this, 1000);
                } else { sosDialog.dismiss(); executaSOS(); }
            }
        };
        hSOSCounter.postDelayed(rSOSCounter, 1000);
    }

    private void executaSOS() {
        String loc = obtineLocatie();
        trimiteSMS(NR_CONTACT, "ALERTA SOS! Am nevoie de ajutor. Locatie: " + loc);
        startActivity(new Intent(MediaStore.ACTION_VIDEO_CAPTURE).putExtra(MediaStore.EXTRA_DURATION_LIMIT, 20));
        hApel.postDelayed(() -> {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
                startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + NR_CONTACT)));
        }, 10000);
    }

    @Override public void onLocationChanged(@NonNull Location location) {
        if (geofenceActiv) {
            boolean isSafe = false;
            for (double[] loc : locatiiSigure) {
                Location safe = new Location(""); safe.setLatitude(loc[0]); safe.setLongitude(loc[1]);
                if (location.distanceTo(safe) < 500) isSafe = true;
            }
            if (!isSafe) {
                new ToneGenerator(AudioManager.STREAM_ALARM, 100).startTone(ToneGenerator.TONE_CDMA_PIP, 500);
                trimiteSMS(NR_CONTACT, "Am parasit zona sigura! Urmarire pornita. Locatie: " + obtineLocatie());
            }
        }
    }

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            if (level == 10) {
                trimiteSMS(NR_CONTACT, "Baterie 10%! Locatia mea finala: " + obtineLocatie());

                Intent saverIntent = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                android.app.PendingIntent pendingIntent = android.app.PendingIntent.getActivity(
                        context, 0, saverIntent, android.app.PendingIntent.FLAG_IMMUTABLE);

                NotificationCompat.Builder b = new NotificationCompat.Builder(context, "meteo_ch")
                        .setSmallIcon(android.R.drawable.ic_lock_idle_low_battery)
                        .setContentTitle("SafeAlert: Baterie Scazuta!")
                        .setContentText("Apasa aici pentru a activa Economisirea Bateriei.")
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setContentIntent(pendingIntent)
                        .setAutoCancel(true);

                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) nm.notify(99, b.build());
            }
        }
    };

    private void pornesteMeteo() {
        rMeteo = new Runnable() {
            @Override public void run() {
                if (meteoActiv) {
                    String[] tipuri = {"SENIN", "FURTUNA", "CUTREMUR", "CANICULA"};
                    String situatie = tipuri[new Random().nextInt(tipuri.length)];
                    if (situatie.equals("CANICULA")) creazaNotificare("Alerta Canicula", "Ai grija sa te hidratezi!");
                    else if (!situatie.equals("SENIN")) {
                        creazaNotificare("SafeAlert Meteo", "Atentie: " + situatie + " detectat!");
                        trimiteSMS(NR_CONTACT, "ALERTA METEO CRITICA: " + situatie);
                    }
                    hMeteo.postDelayed(this, 10000);
                }
            }
        };
        hMeteo.post(rMeteo);
    }

    private void reseteazaInactivitate() {
        hInactiv.removeCallbacks(rInactiv);
        rInactiv = () -> { if (monitorizareInactivitate) startSOSCountDown(); };
        hInactiv.postDelayed(rInactiv, 10000);
    }

    private String obtineLocatie() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Location l = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (l != null) return "http://maps.google.com/?q=" + l.getLatitude() + "," + l.getLongitude();
        }
        return "Locatie indisponibila";
    }

    private void creazaNotificare(String t, String m) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, "meteo_ch")
                .setSmallIcon(android.R.drawable.stat_notify_chat).setContentTitle(t).setContentText(m).setPriority(NotificationCompat.PRIORITY_HIGH);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(new Random().nextInt(100), b.build());
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel c = new NotificationChannel("meteo_ch", "Meteo", NotificationManager.IMPORTANCE_HIGH);
            getSystemService(NotificationManager.class).createNotificationChannel(c);
        }
    }

    private void startVoiceRecognition() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ro-RO");
        speechRecognizer.startListening(i);
    }

    private void setupSpeechListener() {
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onResults(Bundle results) {
                ArrayList<String> m = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null) for (String s : m) if (s.toLowerCase().contains("ajutor")) startSOSCountDown();
                if (isListening) startVoiceRecognition();
            }
            @Override public void onError(int error) { if (isListening) startVoiceRecognition(); }
            @Override public void onReadyForSpeech(Bundle p) {} @Override public void onBeginningOfSpeech() {} @Override public void onRmsChanged(float r) {} @Override public void onBufferReceived(byte[] b) {} @Override public void onEndOfSpeech() {} @Override public void onPartialResults(Bundle p) {} @Override public void onEvent(int e, Bundle p) {}
        });
    }

    private void trimiteSMS(String nr, String m) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED)
            SmsManager.getDefault().sendTextMessage(nr, null, m, null, null);
    }

    @Override public void onSensorChanged(SensorEvent e) { if (monitorizareInactivitate && Math.sqrt(e.values[0]*e.values[0] + e.values[1]*e.values[1] + e.values[2]*e.values[2]) > 13) reseteazaInactivitate(); }
    @Override public void onAccuracyChanged(Sensor s, int a) {} @Override public void onProviderEnabled(@NonNull String p) {} @Override public void onProviderDisabled(@NonNull String p) {}
    @Override
    protected void onResume() {
        super.onResume();

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 1, this);

        if (sensorManager != null) {
            sensorManager.registerListener(this,
                    sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
                    SensorManager.SENSOR_DELAY_NORMAL);
        }
    }
    @Override protected void onDestroy() { super.onDestroy(); try { unregisterReceiver(screenReceiver); } catch (Exception e) {} }
}