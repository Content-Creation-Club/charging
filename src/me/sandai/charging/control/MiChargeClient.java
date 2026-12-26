// Copyright (C) 2026 YorokobiMaster
// SPDX-License-Identifier: Apache-2.0

package me.sandai.charging.control;

import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;

import java.io.IOException;
import java.util.function.Function;

/** Path transactions in the frozen Xiaomi MiCharge v2 interface. */
public final class MiChargeClient implements ChargingControls.Paths {
    public static final ChargingControls CONTROLS = new ChargingControls(new MiChargeClient());

    private static final String DESCRIPTOR = "vendor.xiaomi.hardware.micharge.IMiCharge";
    private static final int GET_PATH = 18;
    private static final int SET_PATH = 43;
    private static final int FLAG_PRIVATE_VENDOR = 0x10000000;

    private IBinder service;

    private MiChargeClient() {}

    @Override public String read(String path) throws IOException {
        return transact(GET_PATH, path, null, Parcel::readString);
    }

    @Override public int write(String path, int value) throws IOException {
        return transact(SET_PATH, path, Integer.toString(value), Parcel::readInt);
    }

    private synchronized <T> T transact(int code, String path, String value, Function<Parcel, T> decode)
            throws IOException {
        if (service == null) {
            service = ServiceManager.checkService(DESCRIPTOR + "/default");
            if (service == null) throw new IOException("MiCharge unavailable");
        }
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeString(path);
            if (value != null) data.writeString(value);
            if (!service.transact(code, data, reply, FLAG_PRIVATE_VENDOR)) {
                throw new IOException("MiCharge transaction rejected: " + path);
            }
            reply.readException();
            return decode.apply(reply);
        } catch (RemoteException e) {
            service = null;
            throw new IOException("MiCharge transaction failed: " + path, e);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }
}
