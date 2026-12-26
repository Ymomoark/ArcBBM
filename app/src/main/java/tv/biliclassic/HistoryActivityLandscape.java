package tv.biliclassic;

/**
 * Orientation variant of HistoryActivity (landscape).
 *
 * Android ignores android:screenOrientation on <activity-alias>,
 * so orientation variants must be real (sub)activities for the
 * manifest orientation to apply before the first frame.
 */
public class HistoryActivityLandscape extends HistoryActivity {
}
