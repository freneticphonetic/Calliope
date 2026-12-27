package dev.alex.calliope
object NativeControl {
    init { System.loadLibrary("sherpa-onnx-jni") }
    external fun providers(): String
    external fun devices(): String
    external fun setProfilePrefix(prefix: String)
}
