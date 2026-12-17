package android.content;
import java.io.File;
// Host-only stub for ProjectFiles tests. Not included in APK.
public abstract class Context {
    public abstract File getFilesDir();
    public abstract File getCacheDir();
}
