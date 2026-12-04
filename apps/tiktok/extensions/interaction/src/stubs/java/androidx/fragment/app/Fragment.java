package androidx.fragment.app;

/** Compile-time stand-in for TikTok's support fragment, whose calls the patch redirects here. */
public class Fragment {
    public boolean shouldShowRequestPermissionRationale(String permission) {
        return false;
    }

    public void requestPermissions(String[] permissions, int requestCode) {
    }

    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
    }
}
