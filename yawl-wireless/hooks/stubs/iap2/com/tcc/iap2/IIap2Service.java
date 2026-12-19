package com.tcc.iap2;

import android.os.IInterface;
import android.os.RemoteException;

/** Compile-only stand-in for the factory iAP2 service interface: only what our hooks call. */
public interface IIap2Service extends IInterface {
	/** Bytes from the phone into the running session's transport. */
	boolean Iap2SvcTransportReadDone(byte[] data, int len) throws RemoteException;
}
