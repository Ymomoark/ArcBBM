package tv.biliclassic.subsettings;

/**
 * Orientation variant of DecoderSettingsActivity (sensor).
 *
 * Android ignores android:screenOrientation on <activity-alias>,
 * so orientation variants must be real (sub)activities for the
 * manifest orientation to apply before the first frame.
 */
public class DecoderSettingsActivitySensor extends DecoderSettingsActivity {
}
