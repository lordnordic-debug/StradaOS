package com.hcn.bluetooth.service;
/** Los números de com.hcn.bluetoothservice 1.0 (HCN MT8127, #200). */
public interface IBluetoothMusicService {
    abstract class Stub extends android.os.Binder {
        static final int TRANSACTION_PlayPause = 1, TRANSACTION_Prev = 2, TRANSACTION_Next = 3, TRANSACTION_isA2dpConnected = 4,
            TRANSACTION_isAvrcpConnected = 5, TRANSACTION_isA2dpPlaying = 6, TRANSACTION_requestA2dp = 7, TRANSACTION_releaseA2dp = 8;
    }
}
