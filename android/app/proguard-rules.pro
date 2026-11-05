# ONNX Runtime (Wakeword) ruft aus nativem Code Java-Klassen per Name auf; R8 darf sie weder entfernen noch umbenennen.
-keep class ai.onnxruntime.** { *; }

# sherpa-onnx (Spracherkennung) liest die Konfigurationsklassen aus nativem Code per Feldname.
-keep class com.k2fsa.sherpa.onnx.** { *; }
# Die Sprachausgabe ruft den Rückruf aus nativem Code als `invoke(float[]): Integer` auf (PiperTts.ChunkSink).
-keep class de.heimdash.assistant.tts.ChunkSink { *; }

# ML Kit (Gesichtserkennung) erzeugt seine Bausteine per Reflexion aus den Klassennamen im Manifest, und die
# eingebaute Erkennung ruft aus nativem Code Java-Klassen per Name auf. Ohne diese Regeln liefert
# FaceDetection.getClient() im Release-Build null, und die Kamera zeigt kein Gesicht.
-keep class com.google.mlkit.** { *; }
-keep class com.google.android.gms.internal.mlkit_** { *; }
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# LiteRT (microWakeWord) ruft aus nativem Code Java-Klassen per Name auf.
-keep class org.tensorflow.lite.** { *; }
-dontwarn org.tensorflow.lite.**
