// Compile-time stand-in for the API 26 class (the build's android.jar is API 23).
// It is on the classpath only and never goes into the APK; the box's own Android has the real one.
package android.webkit;
public abstract class RenderProcessGoneDetail {
    public abstract boolean didCrash();
}
