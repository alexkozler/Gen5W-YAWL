package com.tcc.iap2;

import android.os.Parcel;

import java.util.ArrayList;

/**
 * Stand-in for the factory's iAP2 message: the public calls our hooks
 * make, with the same names and types, and a plain list behind them so host tests can read results.
 * Compile and test only; the car's own class is used on the unit.
 */
public class Iap2NotiMsg {
	private final Iap2ObjGroup root = new Iap2ObjGroup();

	public Iap2NotiMsg() {}

	public Iap2NotiMsg(Parcel in) {
		throw new UnsupportedOperationException("stand-in");
	}

	public Iap2ObjGroup createIap2NotiObjGroup() {
		return new Iap2ObjGroup();
	}

	public Iap2ObjGroup getItemGroup() {
		return root;
	}

	public class Iap2ObjGroup {
		final ArrayList<Iap2ObjItem> items = new ArrayList<Iap2ObjItem>();

		Iap2ObjGroup() {}

		public int getItemCnt() {
			return items.size();
		}

		public int getItemId(int i) {
			return items.get(i).id;
		}

		public int getItemParamType(int i) {
			return items.get(i).type;
		}

		public int[] getIntArrayByIndex(int i) {
			return items.get(i).ints;
		}

		public long[] getLongArrayByIndex(int i) {
			return items.get(i).longs;
		}

		public String[] getStringArrayByIndex(int i) {
			return items.get(i).strs;
		}

		public Iap2ObjGroup[] getGroupArrayByIndex(int i) {
			return items.get(i).groups;
		}

		public Iap2ObjItem getObjItem(int i) {
			return items.get(i);
		}

		public void addObject(Iap2ObjItem item) {
			items.add(item);
		}

		public void addObject(int id, int type, int[] obj) {
			Iap2ObjItem x = new Iap2ObjItem(id, type);
			x.ints = obj;
			items.add(x);
		}

		public void addObject(int id, int type, long[] obj) {
			Iap2ObjItem x = new Iap2ObjItem(id, type);
			x.longs = obj;
			items.add(x);
		}

		public void addObject(int id, int type, String[] obj) {
			Iap2ObjItem x = new Iap2ObjItem(id, type);
			x.strs = obj;
			items.add(x);
		}

		public void addObject(int id, int type, Iap2ObjGroup[] obj) {
			Iap2ObjItem x = new Iap2ObjItem(id, type);
			x.groups = obj;
			items.add(x);
		}

		public void addObject(int id) {
			items.add(new Iap2ObjItem(id, 12));
		}
	}

	public class Iap2ObjItem {
		final int id, type;
		int[] ints;
		long[] longs;
		String[] strs;
		Iap2ObjGroup[] groups;

		Iap2ObjItem(int id, int type) {
			this.id = id;
			this.type = type;
		}

		public int getItemId() {
			return id;
		}

		public int getItemParamType() {
			return type;
		}
	}
}
