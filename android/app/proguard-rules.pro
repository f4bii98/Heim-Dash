# ONNX Runtime (Wakeword) ruft aus nativem Code Java-Klassen per Name auf; R8 darf sie weder entfernen noch umbenennen.
-keep class ai.onnxruntime.** { *; }
