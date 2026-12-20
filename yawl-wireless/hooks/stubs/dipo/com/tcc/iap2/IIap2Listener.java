package com.tcc.iap2;

import android.os.IInterface;
import android.os.RemoteException;

/** Compile-only: who hears of iAP2 links and of what a phone says over them. */
public interface IIap2Listener extends IInterface {
	void connected(int component, String serial) throws RemoteException;

	void disconnected(int component) throws RemoteException;

	void notify(int what, int arg1, int arg2, Iap2NotiMsg msg) throws RemoteException;
}
