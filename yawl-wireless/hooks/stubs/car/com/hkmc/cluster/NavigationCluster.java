package com.hkmc.cluster;

import android.content.Context;

/** Compile-only: the factory's client for the cluster and head-up display. */
public class NavigationCluster {
	public NavigationCluster(Context context) {
	}

	public void responseNaviAliveStatus(boolean isAlive) {
	}

	public void updateOperationStatus(int operationStatus) {
	}

	public void updateTBTInfo(int displayType, int sideStreet, float direction, float distance, int distanceErr,
			int combiSideStreet, int scale, int barGraphLevel, int barGraphLevelErr) {
	}

	public void updateTBTSubInfo(float distance, int distanceErr, int unit, int hours, int minutes, int timeType,
			int timeFormat, float compassDegree, int compassDegreeErr, int estPointType) {
	}

	public void updateTPCrossroadName(CrossroadName crossName) {
	}

	public void updateTPFlexibleDestinationName(DestinationName destName) {
	}

	public static final class CrossroadName {
		public String name;
	}

	public static final class DestinationName {
		public String name;
		public int type;
	}
}
