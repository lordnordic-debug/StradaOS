package com.hcn.bluetooth.service;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import com.falso.bt.App;

/** Imita el Bluetooth de la HCN MT8127 (#200): solo teclas, sin canción. Cualquier orden que no sea de las 6 estudiadas queda como PELIGRO. */
public class BluetoothMusicService extends Service {
    public static boolean conectado = true;

    @Override public IBinder onBind(Intent i) {
        return new Binder() {
            @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) throws android.os.RemoteException {
                if (code > 100) return super.onTransact(code, in, out, flags);
                in.enforceInterface("com.hcn.bluetooth.service.IBluetoothMusicService");
                int r = 0;
                if (code == 4 || code == 5) r = conectado ? 1 : 0;
                else if (code == 6) r = conectado && App.suena ? 1 : 0;
                else if (code <= 3) { App.log("boton " + code); if (code == 1) App.suena = !App.suena; }
                else App.log("PELIGRO orden " + code);
                if (out != null) { out.writeNoException(); out.writeInt(r); }
                return true;
            }
        };
    }
}
