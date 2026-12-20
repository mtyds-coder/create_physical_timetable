package com.mtycreate.physicaltimetable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.mtycreate.physicaltimetable.net.PTNetworking;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(PhysicalTimetable.MODID)
public class PhysicalTimetable {

	public static final String MODID = "create_physical_timetable";
	public static final Logger LOGGER = LogUtils.getLogger();

	public PhysicalTimetable(IEventBus modBus) {
		PTBlocks.register(modBus);
		PTBlockEntities.register(modBus);
		modBus.addListener(PTNetworking::register);
		modBus.addListener(PTBlocks::addCreative);
		LOGGER.info("物理时刻表已加载：物理列车也能跑时刻表了。");
	}
}
