package com.tcc.iap2;

/** Compile-only: an iAP2 message from the factory's iAP2 server. */
public class Iap2NotiMsg {
	public Iap2ObjGroup getItemGroup() {
		return null;
	}

	public class Iap2ObjGroup {
		public int getItemCnt() {
			return 0;
		}

		public int getItemId(int index) {
			return 0;
		}

		public int getItemParamType(int index) {
			return 0;
		}

		public int[] getIntArrayByIndex(int index) {
			return null;
		}

		public long[] getLongArrayByIndex(int index) {
			return null;
		}

		public String[] getStringArrayByIndex(int index) {
			return null;
		}

		public Iap2ObjItem getObjItem(int index) {
			return null;
		}
	}

	public class Iap2ObjItem {
		/** Null unless the item is a byte array. */
		public byte[] getItemByteArray() {
			return null;
		}
	}
}
