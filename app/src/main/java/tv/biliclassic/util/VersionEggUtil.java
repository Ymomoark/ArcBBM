package tv.biliclassic.util;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

/**
 * 关于页版本号连点彩蛋：短时间内连点若干次触发星战字幕动画。
 */
public final class VersionEggUtil {

    private static final int NEED = 5;
    private static final long RESET_MS = 1200L;

    private static int sCount = 0;
    private static long sLast = 0L;
    private static int sUnlockCount = 0;
    private static long sUnlockLast = 0L;

    private VersionEggUtil() {
    }

    public static void attach(final Activity activity, View target) {
        if (activity == null || target == null) {
            return;
        }
        target.setClickable(true);
        target.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                long now = System.currentTimeMillis();
                if (now - sLast > RESET_MS) {
                    sCount = 0;
                }
                sLast = now;
                sCount++;
                // 连点十次版本号：解锁隐藏的高清试看开关（仅现代设备）
                if (now - sUnlockLast > 3000L) {
                    sUnlockCount = 0;
                }
                sUnlockLast = now;
                sUnlockCount++;
                if (sUnlockCount >= 10) {
                    sUnlockCount = 0;
                    if (SdkHelper.getSdkInt() >= 21
                            && !SharedPreferencesUtil.getBoolean(
                                    tv.biliclassic.api.HdTrialApi.KEY_UNLOCKED, false)) {
                        SharedPreferencesUtil.putBoolean(
                                tv.biliclassic.api.HdTrialApi.KEY_UNLOCKED, true);
                        android.widget.Toast.makeText(activity,
                                "已解锁高清试看，去设置里开启",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                }
                if (sCount >= NEED) {
                    sCount = 0;
                    activity.startActivity(new Intent(activity,
                            tv.biliclassic.EasterEggActivity.class));
                }
            }
        });
    }
}
