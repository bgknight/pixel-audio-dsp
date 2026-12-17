# Keep kotlinx.serialization models
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt
-keep,includedescriptorclasses class com.pixeldsp.audio.model.**$$serializer { *; }
-keepclassmembers class com.pixeldsp.audio.model.** {
    *** Companion;
}
-keepclasseswithmembers class com.pixeldsp.audio.model.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Android Bluetooth hidden-API reflection targets if present
-keepclassmembers class android.bluetooth.BluetoothA2dp {
    public *** getCodecStatus(android.bluetooth.BluetoothDevice);
}
-keepclassmembers class android.bluetooth.BluetoothCodecStatus {
    public *** getCodecConfig();
}
-keepclassmembers class android.bluetooth.BluetoothCodecConfig {
    public *** getCodecType();
    public *** getExtendedCodecType();
    public *** getSampleRate();
    public *** getBitsPerSample();
    public *** getCodecSpecific1();
}
