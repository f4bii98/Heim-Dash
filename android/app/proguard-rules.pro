# ONNX Runtime (Wakeword) ruft aus nativem Code Java-Klassen per Name auf; R8 darf sie weder entfernen noch umbenennen.
-keep class ai.onnxruntime.** { *; }

# sherpa-onnx (Spracherkennung) liest die Konfigurationsklassen aus nativem Code per Feldname.
-keep class com.k2fsa.sherpa.onnx.** { *; }
