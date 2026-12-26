package tv.biliclassic.metro;

/**
 * Orientation variant of MetroSetupActivity (portrait).
 *
 * Android ignores android:screenOrientation on <activity-alias>,
 * so orientation variants must be real (sub)activities for the
 * manifest orientation to apply before the first frame.
 */
public class MetroSetupActivityPortrait extends MetroSetupActivity {
}
