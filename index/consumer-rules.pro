# ONNX Runtime's native code creates its Java objects by name. Renamed or
# removed classes end the app the first time a search uses the model.
-keep class ai.onnxruntime.** { *; }
