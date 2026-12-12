package com.mtycreate.physicaltimetable.timetable;

import net.minecraft.nbt.CompoundTag;

/**
 * 一个停靠点：站点名 + 停站时长。
 */
public class StopEntry {

	public static final int MAX_NAME_LENGTH = 48;
	public static final int MIN_DWELL_TICKS = 20;
	public static final int MAX_DWELL_TICKS = 20 * 60 * 10;

	public String station;
	public int dwellTicks;

	public StopEntry(String station, int dwellTicks) {
		this.station = sanitize(station);
		this.dwellTicks = clampDwell(dwellTicks);
	}

	public static String sanitize(String station) {
		if (station == null) {
			return "";
		}
		String trimmed = station.trim();
		return trimmed.length() > MAX_NAME_LENGTH ? trimmed.substring(0, MAX_NAME_LENGTH) : trimmed;
	}

	public static int clampDwell(int ticks) {
		return Math.max(MIN_DWELL_TICKS, Math.min(MAX_DWELL_TICKS, ticks));
	}

	public StopEntry copy() {
		return new StopEntry(station, dwellTicks);
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putString("Station", station);
		tag.putInt("Dwell", dwellTicks);
		return tag;
	}

	public static StopEntry load(CompoundTag tag) {
		return new StopEntry(tag.getString("Station"), tag.getInt("Dwell"));
	}
}
