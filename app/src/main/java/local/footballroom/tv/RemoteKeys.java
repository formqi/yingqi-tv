package local.footballroom.tv;

import android.view.KeyEvent;

final class RemoteKeys {
    static int code(String cmd) {
        switch(cmd) {
            case "up":return KeyEvent.KEYCODE_DPAD_UP;
            case "down":return KeyEvent.KEYCODE_DPAD_DOWN;
            case "left":return KeyEvent.KEYCODE_DPAD_LEFT;
            case "right":return KeyEvent.KEYCODE_DPAD_RIGHT;
            case "ok":return KeyEvent.KEYCODE_DPAD_CENTER;
            case "back":return KeyEvent.KEYCODE_BACK;
            default:return 0;
        }
    }
}
